package io.github.miro93.datashare.util;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.security.SecureRandom;
import java.util.Base64;

/**
 * Jeton public d'un fichier : 128 bits aléatoires, écrits en base64url sans remplissage
 * (22 caractères). Imprévisible, il sert à la fois d'identifiant et de secret du lien.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class TokenGenerator {

    private static final SecureRandom RANDOM = new SecureRandom();

    public static String newToken() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

}
