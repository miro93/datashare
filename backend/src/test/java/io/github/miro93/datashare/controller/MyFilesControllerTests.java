package io.github.miro93.datashare.controller;

import io.github.miro93.datashare.TestcontainersConfiguration;
import io.github.miro93.datashare.client.ClamAvClientService;
import io.github.miro93.datashare.repository.TagRepository;
import io.github.miro93.datashare.service.StorageService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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

    @Autowired
    private TagRepository tagRepository;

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

    private void tag(String token, long ownerId, String... labels) {
        long fileId = this.jdbc.sql("SELECT id_fichier FROM fichier WHERE jeton = ?").param(token)
                .query(Long.class).single();
        this.tagRepository.replaceLinks(fileId, java.util.Arrays.stream(labels)
                .map(label -> this.tagRepository.findOrCreate(ownerId, label)).toList());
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
    void summariesCarryTheirTagsSortedIgnoringCase() throws Exception {
        UUID a = UUID.randomUUID();
        long owner = createUser(a);
        String token = token();
        insertFile(token, owner, Instant.now().minus(1, ChronoUnit.HOURS), Instant.now().plus(1, ChronoUnit.DAYS));
        tag(token, owner, "beta", "Alpha");

        this.mvc.perform(get(FILES).with(jwt().jwt(j -> j.subject(a.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].tags.length()").value(2))
                .andExpect(jsonPath("$[0].tags[0]").value("Alpha"))
                .andExpect(jsonPath("$[0].tags[1]").value("beta"));
    }

    @Test
    void theTagFilterIgnoresCase() throws Exception {
        UUID a = UUID.randomUUID();
        long owner = createUser(a);
        Instant future = Instant.now().plus(1, ChronoUnit.DAYS);
        String tagged = token();
        String other = token();
        insertFile(tagged, owner, Instant.now().minus(2, ChronoUnit.HOURS), future);
        insertFile(other, owner, Instant.now().minus(1, ChronoUnit.HOURS), future);
        tag(tagged, owner, "factures");
        tag(other, owner, "perso");

        this.mvc.perform(get(FILES).param("tag", "FACTURES").with(jwt().jwt(j -> j.subject(a.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].token").value(tagged));
    }

    @Test
    void theTagFilterCombinesWithStatus() throws Exception {
        UUID a = UUID.randomUUID();
        long owner = createUser(a);
        Instant now = Instant.now();
        String live = token();
        String dead = token();
        String deadOther = token();
        insertFile(live, owner, now.minus(3, ChronoUnit.HOURS), now.plus(1, ChronoUnit.DAYS));
        insertFile(dead, owner, now.minus(2, ChronoUnit.DAYS), now.minus(1, ChronoUnit.DAYS));
        insertFile(deadOther, owner, now.minus(2, ChronoUnit.DAYS), now.minus(1, ChronoUnit.DAYS));
        tag(live, owner, "x");
        tag(dead, owner, "x");
        tag(deadOther, owner, "y");

        this.mvc.perform(get(FILES).param("status", "expired").param("tag", "x")
                        .with(jwt().jwt(j -> j.subject(a.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].token").value(dead));
    }

    @Test
    void anUnknownTagGivesAnEmptyList() throws Exception {
        UUID a = UUID.randomUUID();
        long owner = createUser(a);
        String token = token();
        insertFile(token, owner, Instant.now().minus(1, ChronoUnit.HOURS), Instant.now().plus(1, ChronoUnit.DAYS));
        tag(token, owner, "x");

        this.mvc.perform(get(FILES).param("tag", "nope").with(jwt().jwt(j -> j.subject(a.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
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
        // Marquer le contenu purgé met sa clé en file (trigger V7) : on la retire, comme après le vidage de la file.
        this.jdbc.sql("DELETE FROM objet_a_supprimer WHERE cle_stockage = ?").param(key).update();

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

    private org.springframework.test.web.servlet.ResultActions putTags(String token, UUID caller, String body)
            throws Exception {
        return this.mvc.perform(put(FILES + "/" + token + "/tags").with(jwt().jwt(j -> j.subject(caller.toString())))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private java.util.List<String> labelsOfFile(String token) {
        return this.jdbc.sql("SELECT t.libelle FROM tag t JOIN fichier_tag ft ON ft.id_tag = t.id_tag "
                        + "JOIN fichier f ON f.id_fichier = ft.id_fichier WHERE f.jeton = ? ORDER BY t.libelle")
                .param(token).query(String.class).list();
    }

    @Test
    void theOwnerReplacesTheTags() throws Exception {
        UUID a = UUID.randomUUID();
        long owner = createUser(a);
        String token = token();
        insertFile(token, owner, Instant.now(), Instant.now().plus(1, ChronoUnit.DAYS));
        tag(token, owner, "a", "b");

        putTags(token, a, "{\"tags\":[\"b\",\"c\"]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value(token))
                .andExpect(jsonPath("$.tags.length()").value(2))
                .andExpect(jsonPath("$.tags[0]").value("b"))
                .andExpect(jsonPath("$.tags[1]").value("c"));

        this.mvc.perform(get("/api/v1/tags").with(jwt().jwt(j -> j.subject(a.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0]").value("b"))
                .andExpect(jsonPath("$[1]").value("c"));
    }

    @Test
    void anEmptyListRemovesAllTags() throws Exception {
        UUID a = UUID.randomUUID();
        long owner = createUser(a);
        String token = token();
        insertFile(token, owner, Instant.now(), Instant.now().plus(1, ChronoUnit.DAYS));
        tag(token, owner, "a");

        putTags(token, a, "{\"tags\":[]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tags").isEmpty());

        assertThat(labelsOfFile(token)).isEmpty();
    }

    @Test
    void anotherUsersFileIsUnknown() throws Exception {
        UUID a = UUID.randomUUID();
        long ownerA = createUser(a);
        UUID b = UUID.randomUUID();
        long ownerB = createUser(b);
        String token = token();
        insertFile(token, ownerA, Instant.now(), Instant.now().plus(1, ChronoUnit.DAYS));
        tag(token, ownerA, "secret");
        String bToken = token();
        insertFile(bToken, ownerB, Instant.now(), Instant.now().plus(1, ChronoUnit.DAYS));
        tag(bToken, ownerB, "secret");

        putTags(token, b, "{\"tags\":[\"x\"]}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Fichier inconnu"));
        // Même un corps invalide ne révèle rien : le propriétaire est vérifié avant les tags.
        putTags(token, b, "{\"tags\":[\"a,b\"]}").andExpect(status().isNotFound());

        assertThat(labelsOfFile(token)).containsExactly("secret");
    }

    @Test
    void anAnonymousFileIsUnknown() throws Exception {
        UUID a = UUID.randomUUID();
        createUser(a);
        String token = token();
        insertFile(token, null, Instant.now(), Instant.now().plus(1, ChronoUnit.DAYS));

        putTags(token, a, "{\"tags\":[\"x\"]}").andExpect(status().isNotFound());

        assertThat(labelsOfFile(token)).isEmpty();
    }

    @Test
    void anExpiredFileCanBeRetagged() throws Exception {
        UUID a = UUID.randomUUID();
        long owner = createUser(a);
        String token = token();
        insertFile(token, owner, Instant.now().minus(3, ChronoUnit.DAYS), Instant.now().minus(1, ChronoUnit.DAYS));

        putTags(token, a, "{\"tags\":[\"old\"]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("expired"))
                .andExpect(jsonPath("$.tags[0]").value("old"));
    }

    @Test
    void invalidTagsAreRefused() throws Exception {
        UUID a = UUID.randomUUID();
        long owner = createUser(a);
        String token = token();
        insertFile(token, owner, Instant.now(), Instant.now().plus(1, ChronoUnit.DAYS));
        tag(token, owner, "keep");
        String tooMany = "[" + java.util.stream.IntStream.range(0, 21).mapToObj(i -> "\"t" + i + "\"")
                .collect(java.util.stream.Collectors.joining(",")) + "]";

        for (String tags : new String[]{"[\"" + "x".repeat(31) + "\"]", "[\"a,b\"]", tooMany}) {
            putTags(token, a, "{\"tags\":" + tags + "}")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("tags"));
        }

        assertThat(labelsOfFile(token)).containsExactly("keep");
    }

    @Test
    void withoutJwtTagsReplacementIsRefused() throws Exception {
        this.mvc.perform(put(FILES + "/" + token() + "/tags").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tags\":[]}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aTagReusedInAnotherCaseKeepsTheFirstSpelling() throws Exception {
        UUID a = UUID.randomUUID();
        long owner = createUser(a);
        String first = token();
        String second = token();
        insertFile(first, owner, Instant.now(), Instant.now().plus(1, ChronoUnit.DAYS));
        insertFile(second, owner, Instant.now(), Instant.now().plus(1, ChronoUnit.DAYS));
        tag(first, owner, "Factures");

        putTags(second, a, "{\"tags\":[\"factures\"]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tags.length()").value(1))
                .andExpect(jsonPath("$.tags[0]").value("Factures"));
    }

    @Test
    void anotherUsersTagInAnotherCaseIsNeitherReusedNorChanged() throws Exception {
        UUID a = UUID.randomUUID();
        long ownerA = createUser(a);
        UUID b = UUID.randomUUID();
        long ownerB = createUser(b);
        String aToken = token();
        insertFile(aToken, ownerA, Instant.now(), Instant.now().plus(1, ChronoUnit.DAYS));
        String bToken = token();
        insertFile(bToken, ownerB, Instant.now(), Instant.now().plus(1, ChronoUnit.DAYS));
        tag(bToken, ownerB, "secret");

        putTags(aToken, a, "{\"tags\":[\"SECRET\"]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tags.length()").value(1))
                .andExpect(jsonPath("$.tags[0]").value("SECRET"));

        this.mvc.perform(get("/api/v1/tags").with(jwt().jwt(j -> j.subject(a.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0]").value("SECRET"));
        this.mvc.perform(get("/api/v1/tags").with(jwt().jwt(j -> j.subject(b.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0]").value("secret"));
    }

}
