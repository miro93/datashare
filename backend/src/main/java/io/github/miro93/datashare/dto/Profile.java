package io.github.miro93.datashare.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.UUID;

/**
 * Profil renvoyé par GET /api/v1/me (schéma Profile du contrat OpenAPI). {@code id} est
 * l'identifiant Keycloak : la clé interne de la base n'est jamais exposée.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Profile(UUID id, String email, String firstName, String lastName, boolean hasAvatar) {
}
