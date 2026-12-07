package io.github.miro93.datashare.config;

import io.github.miro93.datashare.TestcontainersConfiguration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Le sujet d'un JWT doit être un UUID (identifiant Keycloak) : sinon le jeton est refusé dès sa
 * validation (401), au lieu de provoquer une erreur 500 dans les contrôleurs (issue #27).
 * MockMvc {@code jwt()} contourne le décodeur : on vérifie donc le validateur réellement branché
 * sur le décodeur de l'application.
 */
@Tag("integration")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class JwtSubjectValidationTests {

    @Autowired
    private JwtDecoder decoder;

    @SuppressWarnings("unchecked")
    private OAuth2TokenValidatorResult validate(Consumer<Jwt.Builder> subject) {
        OAuth2TokenValidator<Jwt> validator =
                (OAuth2TokenValidator<Jwt>) ReflectionTestUtils.getField(this.decoder, "jwtValidator");
        Jwt.Builder builder = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .issuer("https://localhost/auth/realms/datashare")
                .audience(List.of("datashare-api"))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300));
        subject.accept(builder);
        return validator.validate(builder.build());
    }

    @Test
    void aUuidSubjectIsAccepted() {
        assertThat(validate(jwt -> jwt.subject(UUID.randomUUID().toString())).hasErrors()).isFalse();
    }

    @Test
    void aSubjectThatIsNotAUuidIsRejected() {
        assertThat(validate(jwt -> jwt.subject("service-account-x")).hasErrors()).isTrue();
    }

    @Test
    void aTokenWithoutSubjectIsRejected() {
        assertThat(validate(jwt -> { }).hasErrors()).isTrue();
    }

}
