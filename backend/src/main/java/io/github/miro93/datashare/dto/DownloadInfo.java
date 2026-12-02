package io.github.miro93.datashare.dto;

import java.time.Instant;

/**
 * Informations affichées avant le téléchargement (schéma DownloadInfo de docs/openapi.yaml).
 *
 * @param size              taille en octets
 * @param passwordProtected si vrai, un mot de passe est exigé pour obtenir un ticket
 */
public record DownloadInfo(String name, String mimeType, long size, Instant expiresAt, boolean passwordProtected) {
}
