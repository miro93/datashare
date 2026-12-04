package io.github.miro93.datashare.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.List;

/**
 * Un fichier de l'historique de l'utilisateur (schéma FileSummary de docs/openapi.yaml).
 *
 * @param token             identifiant public du fichier
 * @param name              nom d'origine du fichier
 * @param size              taille en octets
 * @param uploadedAt        date de dépôt
 * @param expiresAt         fin de validité du lien
 * @param status            {@code "active"} ou {@code "expired"}
 * @param passwordProtected vrai si un mot de passe protège le téléchargement
 * @param tags              tags du fichier
 * @param downloadUrl       lien à partager, absent quand le fichier a expiré
 */
public record FileSummary(
        String token,
        String name,
        long size,
        Instant uploadedAt,
        Instant expiresAt,
        String status,
        boolean passwordProtected,
        List<String> tags,
        @JsonInclude(JsonInclude.Include.NON_NULL) String downloadUrl
) {
}
