package io.github.miro93.datashare.util;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class TokenGeneratorUnitTests {

    @Test
    void theTokenMatchesTheFormatOfTheApiContract() {
        // 128 bits aléatoires en base64url sans remplissage : 22 caractères (docs/openapi.yaml, DownloadToken).
        assertThat(TokenGenerator.newToken()).matches("^[A-Za-z0-9_-]{22}$");
    }

    @Test
    void tokensAreNotRepeated() {
        Set<String> tokens = new HashSet<>();
        for (int i = 0; i < 1_000; i++) {
            tokens.add(TokenGenerator.newToken());
        }
        assertThat(tokens).hasSize(1_000);
    }

}
