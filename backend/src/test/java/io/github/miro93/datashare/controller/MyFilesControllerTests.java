package io.github.miro93.datashare.controller;

import io.github.miro93.datashare.TestcontainersConfiguration;
import io.github.miro93.datashare.client.ClamAvClientService;
import io.github.miro93.datashare.service.StorageService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import software.amazon.awssdk.core.exception.SdkClientException;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * GET /api/v1/files face au contrat docs/openapi.yaml. PostgreSQL est réel ; le stockage S3
 * et l'antivirus sont simulés.
 */
@Tag("integration")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class MyFilesControllerTests {

    private static final String FILES = "/api/v1/files";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient jdbc;

    @MockitoBean
    private StorageService storage;

    @MockitoBean
    private ClamAvClientService antivirus;

    private long createUser(UUID keycloakId) {
        return this.jdbc.sql("INSERT INTO utilisateur (id_keycloak) VALUES (?) RETURNING id_utilisateur")
                .param(keycloakId).query(Long.class).single();
    }

    private void insertFile(String token, Long ownerId, Instant sentAt, Instant expiresAt) {
        this.jdbc.sql("INSERT INTO fichier (jeton, nom_original, type_mime, taille_octets, cle_stockage, "
                        + "date_envoi, date_expiration, id_utilisateur) VALUES (?, ?, 'text/plain', 5, ?, ?, ?, ?)")
                .param(token).param(token + ".txt").param(UUID.randomUUID().toString())
                .param(Timestamp.from(sentAt)).param(Timestamp.from(expiresAt)).param(ownerId)
                .update();
    }

    private String storageKeyOf(String token) {
        return this.jdbc.sql("SELECT cle_stockage FROM fichier WHERE jeton = ?").param(token)
                .query(String.class).single();
    }

    private int fileRows(String token) {
        return this.jdbc.sql("SELECT count(*) FROM fichier WHERE jeton = ?").param(token)
                .query(Integer.class).single();
    }

    private int queuedKeys(String storageKey) {
        return this.jdbc.sql("SELECT count(*) FROM objet_a_supprimer WHERE cle_stockage = ?").param(storageKey)
                .query(Integer.class).single();
    }

    private static String token() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 22);
    }

    @Test
    void withoutJwtTheListIsRefused() throws Exception {
        this.mvc.perform(get(FILES)).andExpect(status().isUnauthorized());
    }

    @Test
    void aUserSeesOnlyHisActiveFilesNewestFirst() throws Exception {
        UUID a = UUID.randomUUID();
        long ownerA = createUser(a);
        long ownerB = createUser(UUID.randomUUID());
        Instant now = Instant.now();
        Instant future = now.plus(3, ChronoUnit.DAYS);
        String older = token();
        String newer = token();
        insertFile(older, ownerA, now.minus(2, ChronoUnit.HOURS), future);
        insertFile(newer, ownerA, now.minus(1, ChronoUnit.HOURS), future);
        insertFile(token(), ownerB, now, future);
        insertFile(token(), null, now, future);

        this.mvc.perform(get(FILES).with(jwt().jwt(j -> j.subject(a.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].token").value(newer))
                .andExpect(jsonPath("$[1].token").value(older))
                .andExpect(jsonPath("$[0].status").value("active"))
                .andExpect(jsonPath("$[0].downloadUrl").value("https://localhost/" + newer))
                .andExpect(jsonPath("$[0].passwordProtected").value(false))
                .andExpect(jsonPath("$[0].tags").isEmpty());
    }

    @Test
    void statusAllIncludesExpiredFiles() throws Exception {
        UUID a = UUID.randomUUID();
        long owner = createUser(a);
        Instant now = Instant.now();
        insertFile(token(), owner, now.minus(2, ChronoUnit.DAYS), now.minus(1, ChronoUnit.DAYS));
        insertFile(token(), owner, now.minus(1, ChronoUnit.HOURS), now.plus(1, ChronoUnit.DAYS));

        this.mvc.perform(get(FILES).param("status", "all").with(jwt().jwt(j -> j.subject(a.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[?(@.status=='expired')]").isNotEmpty())
                .andExpect(jsonPath("$[?(@.status=='expired')].downloadUrl").doesNotExist());
    }

    @Test
    void aSummaryNeverExposesInternalKeys() throws Exception {
        UUID a = UUID.randomUUID();
        long owner = createUser(a);
        Instant now = Instant.now();
        insertFile(token(), owner, now, now.plus(1, ChronoUnit.DAYS));

        this.mvc.perform(get(FILES).with(jwt().jwt(j -> j.subject(a.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].storageKey").doesNotExist())
                .andExpect(jsonPath("$[0].id").doesNotExist())
                .andExpect(jsonPath("$[0].cle_stockage").doesNotExist());
    }

    @Test
    void anUnknownStatusReturns400Problem() throws Exception {
        this.mvc.perform(get(FILES).param("status", "recent")
                        .with(jwt().jwt(j -> j.subject(UUID.randomUUID().toString()))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.title").value("Filtre invalide"));
    }

    @Test
    void aNewUserGetsAnEmptyList() throws Exception {
        UUID fresh = UUID.randomUUID();

        this.mvc.perform(get(FILES).with(jwt().jwt(j -> j.subject(fresh.toString()))))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));

        Integer rows = this.jdbc.sql("SELECT count(*) FROM utilisateur WHERE id_keycloak = ?")
                .param(fresh).query(Integer.class).single();
        assertThat(rows).isZero();
    }

    @Test
    void theOwnerDeletesHisFile() throws Exception {
        UUID a = UUID.randomUUID();
        long owner = createUser(a);
        String token = token();
        insertFile(token, owner, Instant.now(), Instant.now().plus(1, ChronoUnit.DAYS));
        String key = storageKeyOf(token);

        this.mvc.perform(delete(FILES + "/" + token).with(jwt().jwt(j -> j.subject(a.toString()))))
                .andExpect(status().isNoContent());

        assertThat(fileRows(token)).isZero();
        verify(this.storage).deleteFile(key);
        assertThat(queuedKeys(key)).isZero();
    }

    @Test
    void anotherUserCannotDeleteIt() throws Exception {
        long owner = createUser(UUID.randomUUID());
        UUID intruder = UUID.randomUUID();
        createUser(intruder);
        String token = token();
        insertFile(token, owner, Instant.now(), Instant.now().plus(1, ChronoUnit.DAYS));

        this.mvc.perform(delete(FILES + "/" + token).with(jwt().jwt(j -> j.subject(intruder.toString()))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Fichier inconnu"));

        assertThat(fileRows(token)).isEqualTo(1);
        verify(this.storage, never()).deleteFile(any());
    }

    @Test
    void deletingTwiceReturns404() throws Exception {
        UUID a = UUID.randomUUID();
        long owner = createUser(a);
        String token = token();
        insertFile(token, owner, Instant.now(), Instant.now().plus(1, ChronoUnit.DAYS));

        this.mvc.perform(delete(FILES + "/" + token).with(jwt().jwt(j -> j.subject(a.toString()))))
                .andExpect(status().isNoContent());
        this.mvc.perform(delete(FILES + "/" + token).with(jwt().jwt(j -> j.subject(a.toString()))))
                .andExpect(status().isNotFound());
    }

    @Test
    void anExpiredFileCanBeDeleted() throws Exception {
        UUID a = UUID.randomUUID();
        long owner = createUser(a);
        String token = token();
        Instant now = Instant.now();
        insertFile(token, owner, now.minus(2, ChronoUnit.DAYS), now.minus(1, ChronoUnit.DAYS));
        String key = storageKeyOf(token);

        this.mvc.perform(delete(FILES + "/" + token).with(jwt().jwt(j -> j.subject(a.toString()))))
                .andExpect(status().isNoContent());

        assertThat(fileRows(token)).isZero();
        verify(this.storage).deleteFile(key);
        assertThat(queuedKeys(key)).isZero();
    }

    @Test
    void anAnonymousFileCannotBeDeleted() throws Exception {
        UUID a = UUID.randomUUID();
        createUser(a);
        String token = token();
        insertFile(token, null, Instant.now(), Instant.now().plus(1, ChronoUnit.DAYS));

        this.mvc.perform(delete(FILES + "/" + token).with(jwt().jwt(j -> j.subject(a.toString()))))
                .andExpect(status().isNotFound());

        assertThat(fileRows(token)).isEqualTo(1);
        verify(this.storage, never()).deleteFile(any());
    }

    @Test
    void aCallerWithoutAccountGets404() throws Exception {
        long owner = createUser(UUID.randomUUID());
        String token = token();
        insertFile(token, owner, Instant.now(), Instant.now().plus(1, ChronoUnit.DAYS));

        this.mvc.perform(delete(FILES + "/" + token).with(jwt().jwt(j -> j.subject(UUID.randomUUID().toString()))))
                .andExpect(status().isNotFound());

        assertThat(fileRows(token)).isEqualTo(1);
    }

    @Test
    void aPurgedFileIsDeletedWithoutTouchingStorage() throws Exception {
        UUID a = UUID.randomUUID();
        long owner = createUser(a);
        String token = token();
        Instant now = Instant.now();
        insertFile(token, owner, now.minus(2, ChronoUnit.DAYS), now.minus(1, ChronoUnit.DAYS));
        this.jdbc.sql("UPDATE fichier SET date_purge_contenu = now() WHERE jeton = ?").param(token).update();
        String key = storageKeyOf(token);

        this.mvc.perform(delete(FILES + "/" + token).with(jwt().jwt(j -> j.subject(a.toString()))))
                .andExpect(status().isNoContent());

        assertThat(fileRows(token)).isZero();
        verify(this.storage, never()).deleteFile(any());
        assertThat(queuedKeys(key)).isZero();
    }

    @Test
    void aStorageFailureStillAnswers204AndKeepsTheKeyQueued() throws Exception {
        UUID a = UUID.randomUUID();
        long owner = createUser(a);
        String token = token();
        insertFile(token, owner, Instant.now(), Instant.now().plus(1, ChronoUnit.DAYS));
        String key = storageKeyOf(token);
        willThrow(SdkClientException.create("down")).given(this.storage).deleteFile(any());

        this.mvc.perform(delete(FILES + "/" + token).with(jwt().jwt(j -> j.subject(a.toString()))))
                .andExpect(status().isNoContent());

        assertThat(fileRows(token)).isZero();
        assertThat(queuedKeys(key)).isEqualTo(1);
    }

    @Test
    void withoutJwtDeletionIsRefused() throws Exception {
        this.mvc.perform(delete(FILES + "/" + token())).andExpect(status().isUnauthorized());
    }

}
