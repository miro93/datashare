package io.github.miro93.datashare.dto;

import java.time.Instant;

/**
 * Réponse à un dépôt réussi (schéma FileCreated de docs/openapi.yaml).
 *
 * @param token       identifiant public du fichier
 * @param downloadUrl lien à partager
 * @param name        nom d'origine du fichier
 * @param size        taille en octets
 * @param expiresAt   fin de validité du lien
 */
public record FileCreated(String token, String downloadUrl, String name, long size, Instant expiresAt) {
}
