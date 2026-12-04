package io.github.miro93.datashare.dto;

import io.github.miro93.datashare.validation.NotEmptyFile;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.web.multipart.MultipartFile;

/**
 * Champs du formulaire de dépôt (schéma FileUploadRequest de docs/openapi.yaml).
 * Seul le fichier est obligatoire. Les tags sont lus à part, valeur par valeur, par le contrôleur.
 */
public record UploadFileRequest(
        @NotNull(message = "Le fichier est obligatoire") @NotEmptyFile MultipartFile file,
        // 72 : au-delà, BCrypt ignore la fin du mot de passe.
        @Size(min = 6, max = 72, message = "Le mot de passe doit contenir entre 6 et 72 caractères") String password,
        @Min(value = 1, message = "La durée de validité est d'au moins 1 jour")
        @Max(value = 7, message = "La durée de validité est d'au plus 7 jours") Integer expiresInDays
) {
}
