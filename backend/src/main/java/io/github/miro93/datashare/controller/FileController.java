package io.github.miro93.datashare.controller;

import io.github.miro93.datashare.dto.FileCreated;
import io.github.miro93.datashare.dto.UploadFileRequest;
import io.github.miro93.datashare.service.UploadFileService;
import io.github.miro93.datashare.validation.ValidationRuntimeHints;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.ImportRuntimeHints;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.UUID;

@RestController
@ImportRuntimeHints(ValidationRuntimeHints.class)
@RequestMapping("/api/v1/files")
@RequiredArgsConstructor
public class FileController {

    private final UploadFileService uploadFileService;

    /**
     * Dépôt d'un fichier, avec ou sans compte : sans JWT, le fichier n'a pas de propriétaire.
     * L'identité vient du JWT validé (jamais d'un paramètre de la requête).
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    FileCreated uploadFile(@Valid @ModelAttribute UploadFileRequest uploadFileRequest,
                           @AuthenticationPrincipal Jwt jwt) throws IOException {
        final UUID keycloakId = jwt != null ? UUID.fromString(jwt.getSubject()) : null;

        return uploadFileService.upload(uploadFileRequest, keycloakId);
    }

}
