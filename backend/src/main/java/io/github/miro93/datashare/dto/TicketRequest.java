package io.github.miro93.datashare.dto;

import jakarta.validation.constraints.Size;

/**
 * Demande de ticket (schéma TicketRequest de docs/openapi.yaml). Le mot de passe n'est
 * obligatoire que si le fichier est protégé.
 */
public record TicketRequest(
        @Size(min = 6, max = 72, message = "Le mot de passe doit contenir entre 6 et 72 caractères") String password
) {
}
