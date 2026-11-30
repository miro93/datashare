package io.github.miro93.datashare.user;

import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Profil renvoyé par GET /api/v1/me (schéma Profile du contrat OpenAPI). */
@JsonInclude(JsonInclude.Include.NON_NULL)
record Profile(UUID id, String email, String firstName, String lastName, boolean hasAvatar) {
}
