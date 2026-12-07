package io.github.miro93.datashare.controller;

import io.github.miro93.datashare.TestcontainersConfiguration;
import io.github.miro93.datashare.client.ClamAvClientService;
import io.github.miro93.datashare.exception.FileUploadExceptions;
import io.github.miro93.datashare.service.StorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockPart;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * POST /api/v1/files face au contrat docs/openapi.yaml. PostgreSQL est réel ; le stockage S3
 * et l'antivirus sont simulés (ils ont leurs propres tests unitaires).
 */
@Tag("integration")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class FileControllerTests {

    private static final String FILES = "/api/v1/files";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient jdbc;

    @MockitoBean
    private StorageService storage;

    @MockitoBean
    private ClamAvClientService antivirus;

    private static MockMultipartFile file(String filename, String content) {
        return new MockMultipartFile("file", filename, "text/plain", content.getBytes(StandardCharsets.UTF_8));
    }

    private static MockMultipartFile report() {
        return file("compte-rendu.txt", "Bonjour, voici le compte rendu.");
    }

    @BeforeEach
    void storageAccepts() throws IOException {
        given(this.storage.sendFile(any())).willAnswer(invocation -> UUID.randomUUID().toString());
    }

    private Map<String, Object> rowOf(MvcResult result) throws Exception {
        String token = com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$.token");
        return this.jdbc.sql("SELECT * FROM fichier WHERE jeton = ?").param(token).query().singleRow();
    }

    @Test
    void anAnonymousUploadReturnsTheDownloadLink() throws Exception {
        MvcResult result = this.mvc.perform(multipart(FILES).file(report()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").value(matchesPattern("^[A-Za-z0-9_-]{22}$")))
                .andExpect(jsonPath("$.downloadUrl").value(matchesPattern("^https://.+/[A-Za-z0-9_-]{22}$")))
                .andExpect(jsonPath("$.name").value("compte-rendu.txt"))
                .andExpect(jsonPath("$.size").value(31))
                .andExpect(jsonPath("$.expiresAt").exists())
                // La clé interne et la clé de stockage ne sortent jamais de l'API.
                .andExpect(jsonPath("$.id").doesNotExist())
                .andExpect(jsonPath("$.storageKey").doesNotExist())
                .andReturn();

        Map<String, Object> row = rowOf(result);
        assertThat(row.get("nom_original")).isEqualTo("compte-rendu.txt");
        assertThat(row.get("type_mime")).isEqualTo("text/plain");
        assertThat(row.get("taille_octets")).isEqualTo(31L);
        assertThat(row.get("id_utilisateur")).isNull();
        assertThat(row.get("hash_mot_de_passe")).isNull();
        assertThat(row.get("date_purge_contenu")).isNull();
    }

    @Test
    void aConnectedUploadBelongsToTheUserOfTheToken() throws Exception {
        UUID keycloakId = UUID.randomUUID();

        MvcResult result = this.mvc
                .perform(multipart(FILES).file(report()).with(jwt().jwt(token -> token.subject(keycloakId.toString()))))
                .andExpect(status().isCreated())
                .andReturn();

        Long owner = this.jdbc.sql("SELECT id_utilisateur FROM utilisateur WHERE id_keycloak = ?")
                .param(keycloakId)
                .query(Long.class)
                .single();
        assertThat(rowOf(result).get("id_utilisateur")).isEqualTo(owner);
    }

    @Test
    void anInvalidTokenIsRejectedRatherThanTreatedAsAnonymous() throws Exception {
        this.mvc.perform(multipart(FILES).file(report()).header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());

        verify(this.storage, never()).sendFile(any());
    }

    @Test
    void passwordAndLifetimeAreApplied() throws Exception {
        MvcResult result = this.mvc
                .perform(multipart(FILES).file(report()).param("password", "secret123").param("expiresInDays", "1"))
                .andExpect(status().isCreated())
                .andReturn();

        Map<String, Object> row = rowOf(result);
        assertThat((String) row.get("hash_mot_de_passe")).startsWith("$2").doesNotContain("secret123");
        Boolean expiresInOneDay = this.jdbc
                .sql("SELECT date_expiration BETWEEN now() + INTERVAL '23 hours' AND now() + INTERVAL '25 hours' "
                        + "FROM fichier WHERE jeton = ?")
                .param(row.get("jeton"))
                .query(Boolean.class)
                .single();
        assertThat(expiresInOneDay).isTrue();
    }

    @Test
    void aPasswordUnderSixCharactersIsAValidationError() throws Exception {
        this.mvc.perform(multipart(FILES).file(report()).param("password", "court"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.errors[0].field").value("password"))
                .andExpect(jsonPath("$.errors[0].message").isNotEmpty());

        verify(this.storage, never()).sendFile(any());
    }

    @Test
    void theLifetimeIsLimitedToSevenDays() throws Exception {
        this.mvc.perform(multipart(FILES).file(report()).param("expiresInDays", "8"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("expiresInDays"));
        this.mvc.perform(multipart(FILES).file(report()).param("expiresInDays", "0"))
                .andExpect(status().isBadRequest());
        this.mvc.perform(multipart(FILES).file(report()).param("expiresInDays", "demain"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void theFileIsRequired() throws Exception {
        this.mvc.perform(post(FILES).contentType(MediaType.MULTIPART_FORM_DATA).param("password", "secret123"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("file"));
    }

    @Test
    void anEmptyFileIsAValidationError() throws Exception {
        this.mvc.perform(multipart(FILES).file(file("vide.txt", "")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[0].field").value("file"))
                .andExpect(jsonPath("$.errors[0].message").value("Le fichier est vide"));

        verify(this.storage, never()).sendFile(any());
    }

    private List<String> tagsOf(MvcResult result) throws Exception {
        return this.jdbc.sql("""
                        SELECT t.libelle FROM fichier_tag ft
                        JOIN tag t ON t.id_tag = ft.id_tag
                        JOIN fichier f ON f.id_fichier = ft.id_fichier
                        WHERE f.jeton = ?
                        ORDER BY lower(t.libelle)
                        """)
                .param(rowOf(result).get("jeton"))
                .query(String.class)
                .list();
    }

    private long fileCount() {
        return this.jdbc.sql("SELECT count(*) FROM fichier").query(Long.class).single();
    }

    @Test
    void aConnectedUploadStoresItsTags() throws Exception {
        UUID keycloakId = UUID.randomUUID();

        MvcResult result = this.mvc
                .perform(multipart(FILES).file(report()).param("tags", "factures", " Perso ", "FACTURES")
                        .with(jwt().jwt(token -> token.subject(keycloakId.toString()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tags").doesNotExist())
                .andReturn();

        assertThat(tagsOf(result)).containsExactly("factures", "Perso");

        this.mvc.perform(get(FILES).with(jwt().jwt(token -> token.subject(keycloakId.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].tags.length()").value(2))
                .andExpect(jsonPath("$[0].tags[0]").value("factures"))
                .andExpect(jsonPath("$[0].tags[1]").value("Perso"));
    }

    @Test
    void tagsSentAsMultipartPartsAreDecodedAsUtf8() throws Exception {
        // .param() contourne le découpage multipart de Tomcat : ici, de vraies parties encodées en UTF-8.
        UUID keycloakId = UUID.randomUUID();

        MvcResult result = this.mvc
                .perform(multipart(FILES).file(report())
                        .part(new MockPart("tags", "été".getBytes(StandardCharsets.UTF_8)))
                        .part(new MockPart("tags", "Ünïcødé ✓".getBytes(StandardCharsets.UTF_8)))
                        .with(jwt().jwt(token -> token.subject(keycloakId.toString()))))
                .andExpect(status().isCreated())
                .andReturn();

        assertThat(tagsOf(result)).containsExactly("été", "Ünïcødé ✓");
    }

    @Test
    void anAnonymousUploadWithTagsIsRefused() throws Exception {
        long filesBefore = fileCount();

        this.mvc.perform(multipart(FILES).file(report()).param("tags", "factures"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[0].field").value("tags"))
                .andExpect(jsonPath("$.errors[0].message").value("Les tags sont réservés aux utilisateurs connectés"));

        assertThat(fileCount()).isEqualTo(filesBefore);
        verify(this.storage, never()).sendFile(any());
        verify(this.antivirus, never()).scanHasMalware(any());
    }

    @Test
    void aSingleValueWithACommaIsRefused() throws Exception {
        this.mvc.perform(multipart(FILES).file(report()).param("tags", "a,b")
                        .with(jwt().jwt(token -> token.subject(UUID.randomUUID().toString()))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("tags"))
                .andExpect(jsonPath("$.errors[0].message").value("Un tag ne peut pas contenir de virgule"));

        verify(this.storage, never()).sendFile(any());
    }

    @Test
    void anUploadWithoutTagsStillWorks() throws Exception {
        MvcResult result = this.mvc
                .perform(multipart(FILES).file(report())
                        .with(jwt().jwt(token -> token.subject(UUID.randomUUID().toString()))))
                .andExpect(status().isCreated())
                .andReturn();

        assertThat(tagsOf(result)).isEmpty();
    }

    @Test
    void aBlacklistedExtensionIsAnUnsupportedMediaType() throws Exception {
        this.mvc.perform(multipart(FILES).file(file("jeu.EXE", "contenu")))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(415))
                .andExpect(jsonPath("$.title").isNotEmpty());

        verify(this.storage, never()).sendFile(any());
    }

    @Test
    void anExecutableRenamedAsAnImageIsAnUnsupportedMediaType() throws Exception {
        MockMultipartFile disguised = new MockMultipartFile("file", "photo.jpg", "image/jpeg",
                new byte[]{0x4D, 0x5A, (byte) 0x90, 0x00, 0x03, 0x00, 0x00, 0x00});

        this.mvc.perform(multipart(FILES).file(disguised)).andExpect(status().isUnsupportedMediaType());

        verify(this.storage, never()).sendFile(any());
    }

    @Test
    void anInfectedFileIsRejectedAndNothingIsKept() throws Exception {
        given(this.antivirus.scanHasMalware(any())).willReturn(true);

        this.mvc.perform(multipart(FILES).file(report()))
                .andExpect(status().is(422))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(422));

        verify(this.storage, never()).sendFile(any());
    }

    @Test
    void theUploadIsRefusedWhenTheAntivirusIsUnavailable() throws Exception {
        given(this.antivirus.scanHasMalware(any())).willThrow(new FileUploadExceptions.AntivirusUnavailable(null));

        this.mvc.perform(multipart(FILES).file(report()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503));

        verify(this.storage, never()).sendFile(any());
    }

}
