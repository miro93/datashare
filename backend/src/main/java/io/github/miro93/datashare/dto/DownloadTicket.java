package io.github.miro93.datashare.dto;

import java.time.Instant;

/**
 * Ticket de téléchargement (schéma DownloadTicket de docs/openapi.yaml).
 *
 * @param ticket valeur opaque à usage unique
 */
public record DownloadTicket(String ticket, Instant expiresAt) {
}
