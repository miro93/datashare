package io.github.miro93.datashare.exception;

import io.github.miro93.datashare.TestcontainersConfiguration;
import io.github.miro93.datashare.client.ClamAvClientService;
import io.github.miro93.datashare.service.StorageService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Corps multipart tronqué (trouvé par le scan OWASP ZAP) : c'est une erreur du client, pas du
 * serveur. MockMvc ne passe pas par l'analyseur multipart de Tomcat, d'où le vrai port HTTP.
 * Limites abaissées à 1 Ko pour vérifier que le fichier trop volumineux garde son 413.
 */
@Tag("integration")
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"spring.servlet.multipart.max-file-size=1KB", "spring.servlet.multipart.max-request-size=2KB"})
class MalformedMultipartTests {

    private static final String TRUNCATED_BODY = """
            --XX\r
            Content-Disposition: form-data; name="file"; filename="a.txt"\r
            Content-Type: text/plain\r
            \r
            hello""";

    @LocalServerPort
    private int port;

    @MockitoBean
    private StorageService storage;

    @MockitoBean
    private ClamAvClientService antivirus;

    private HttpResponse<String> postMultipart(String body) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + this.port + "/api/v1/files"))
                .header("Content-Type", "multipart/form-data; boundary=XX")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }
    }

    @Test
    void aTruncatedMultipartBodyIsABadRequest() throws IOException, InterruptedException {
        HttpResponse<String> response = postMultipart(TRUNCATED_BODY);

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
        assertThat(response.body()).doesNotContain("Exception");
    }

    @Test
    void aFileOverTheLimitIsStillContentTooLarge() throws IOException, InterruptedException {
        String body = TRUNCATED_BODY + "x".repeat(1500) + "\r\n--XX--\r\n";

        assertThat(postMultipart(body).statusCode()).isEqualTo(413);
    }

}
