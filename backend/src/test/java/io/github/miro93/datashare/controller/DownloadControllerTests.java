package io.github.miro93.datashare.controller;

import io.github.miro93.datashare.TestcontainersConfiguration;
import io.github.miro93.datashare.service.StorageService;
import io.github.miro93.datashare.util.TokenGenerator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Téléchargement par lien (US02) face au contrat docs/openapi.yaml. Aucune requête ne porte
 * de JWT : ces endpoints sont publics. PostgreSQL est réel, le stockage S3 est simulé.
 */
@Tag("integration")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class DownloadControllerTests {

    private static final byte[] CONTENT = "Bonjour, voici le compte rendu.".getBytes(StandardCharsets.UTF_8);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private StorageService storage;

    /** Crée un fichier en base et renvoie son jeton. */
    private String file(String name, String password, String expiration) {
        String token = TokenGenerator.newToken();
        this.jdbc.sql("INSERT INTO fichier (jeton, nom_original, type_mime, taille_octets, cle_stockage, "
                        + "hash_mot_de_passe, date_expiration) VALUES (?, ?, 'text/plain', ?, ?, ?, now() + ?::interval)")
                .params(token, name, CONTENT.length, "cle-" + token,
                        password != null ? this.passwordEncoder.encode(password) : null, expiration)
                .update();
        given(this.storage.openFile("cle-" + token)).willAnswer(invocation -> new ByteArrayInputStream(CONTENT));
        return token;
    }

    private String file() {
        return file("compte-rendu.txt", null, "3 days");
    }

    private static MockHttpServletRequestBuilder ticketRequest(String token, String password) {
        MockHttpServletRequestBuilder request = post("/api/v1/downloads/{token}/tickets", token);
        return password == null ? request
                : request.contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"" + password + "\"}");
    }

    private String ticket(String token, String password) throws Exception {
        String body = this.mvc.perform(ticketRequest(token, password))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return com.jayway.jsonpath.JsonPath.read(body, "$.ticket");
    }

    @Test
    void theMetadataAreVisibleBeforeTheDownload() throws Exception {
        this.mvc.perform(get("/api/v1/downloads/{token}", file()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("compte-rendu.txt"))
                .andExpect(jsonPath("$.mimeType").value("text/plain"))
                .andExpect(jsonPath("$.size").value(CONTENT.length))
                .andExpect(jsonPath("$.expiresAt").exists())
                .andExpect(jsonPath("$.passwordProtected").value(false))
                // Seuls les cinq champs du contrat sortent : ni clé interne, ni clé de stockage, ni hash.
                .andExpect(jsonPath("$.length()").value(5));
    }

    @Test
    void aProtectedFileIsAnnounced() throws Exception {
        this.mvc.perform(get("/api/v1/downloads/{token}", file("secret.txt", "secret123", "3 days")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passwordProtected").value(true))
                .andExpect(jsonPath("$.length()").value(5));
    }

    @Test
    void anUnknownLinkIsNotFoundOnEveryEndpoint() throws Exception {
        String unknown = TokenGenerator.newToken();

        this.mvc.perform(get("/api/v1/downloads/{token}", unknown))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").isNotEmpty());
        this.mvc.perform(ticketRequest(unknown, null)).andExpect(status().isNotFound());
        this.mvc.perform(get("/api/v1/downloads/{token}/content", unknown).param("ticket", "x"))
                .andExpect(status().isNotFound());
        this.mvc.perform(get("/api/v1/downloads/{token}", "trop-court")).andExpect(status().isNotFound());
    }

    @Test
    void anExpiredLinkIsGoneOnEveryEndpoint() throws Exception {
        String expired = file("ancien.txt", null, "-1 minute");

        this.mvc.perform(get("/api/v1/downloads/{token}", expired))
                .andExpect(status().isGone())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(410));
        this.mvc.perform(ticketRequest(expired, null)).andExpect(status().isGone());
        this.mvc.perform(get("/api/v1/downloads/{token}/content", expired).param("ticket", "x"))
                .andExpect(status().isGone());
    }

    @Test
    void theFileIsDownloadedInExchangeForATicket() throws Exception {
        String token = file("Compte rendu d'été.txt", null, "3 days");

        this.mvc.perform(ticketRequest(token, null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ticket").value(matchesPattern("^[A-Za-z0-9_-]{22}$")))
                .andExpect(jsonPath("$.expiresAt").exists());

        this.mvc.perform(get("/api/v1/downloads/{token}/content", token).param("ticket", ticket(token, null)))
                .andExpect(status().isOk())
                // Jamais le type réel : un fichier HTML déposé ne doit pas s'afficher sur notre domaine.
                .andExpect(header().string("Content-Type", "application/octet-stream"))
                .andExpect(header().string("Content-Length", Integer.toString(CONTENT.length)))
                // Nom d'origine, accents compris (filename*), avec un nom de repli sans accent.
                .andExpect(header().string("Content-Disposition", matchesPattern(
                        "^attachment; .*filename\\*=UTF-8''Compte%20rendu%20d%27%C3%A9t%C3%A9\\.txt$")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().bytes(CONTENT));
    }

    @Test
    void aTicketCannotBeUsedTwice() throws Exception {
        String token = file();
        String ticket = ticket(token, null);

        this.mvc.perform(get("/api/v1/downloads/{token}/content", token).param("ticket", ticket))
                .andExpect(status().isOk());
        this.mvc.perform(get("/api/v1/downloads/{token}/content", token).param("ticket", ticket))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void theContentIsRefusedWithoutAValidTicket() throws Exception {
        String token = file();
        String ticketOfAnotherFile = ticket(file(), null);

        this.mvc.perform(get("/api/v1/downloads/{token}/content", token)).andExpect(status().isForbidden());
        this.mvc.perform(get("/api/v1/downloads/{token}/content", token).param("ticket", "invente"))
                .andExpect(status().isForbidden());
        this.mvc.perform(get("/api/v1/downloads/{token}/content", token).param("ticket", ticketOfAnotherFile))
                .andExpect(status().isForbidden());

        verify(this.storage, never()).openFile(any());
    }

    @Test
    void aProtectedFileNeedsItsPassword() throws Exception {
        String token = file("secret.txt", "secret123", "3 days");

        this.mvc.perform(ticketRequest(token, null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("password"));
        this.mvc.perform(ticketRequest(token, "mauvais1"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403));

        this.mvc.perform(get("/api/v1/downloads/{token}/content", token).param("ticket", ticket(token, "secret123")))
                .andExpect(status().isOk())
                .andExpect(content().bytes(CONTENT));
    }

    @Test
    void aPasswordUnderSixCharactersIsAValidationError() throws Exception {
        this.mvc.perform(ticketRequest(file("secret.txt", "secret123", "3 days"), "court"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("password"));
    }

    @Test
    void passwordAttemptsAreLimitedPerFile() throws Exception {
        String token = file("secret.txt", "secret123", "3 days");
        String otherToken = file("autre.txt", "secret123", "3 days");

        for (int i = 0; i < 5; i++) {
            this.mvc.perform(ticketRequest(token, "mauvais1")).andExpect(status().isForbidden());
        }

        // Même le bon mot de passe est refusé tant que le délai n'est pas écoulé.
        this.mvc.perform(ticketRequest(token, "secret123"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", matchesPattern("^[1-9][0-9]*$")))
                .andExpect(jsonPath("$.status").value(429));
        // Un autre fichier n'est pas touché.
        this.mvc.perform(ticketRequest(otherToken, "secret123")).andExpect(status().isCreated());
    }

}
