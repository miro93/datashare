package io.github.miro93.datashare.controller;

import io.github.miro93.datashare.dto.FileCreated;
import io.github.miro93.datashare.dto.FileSummary;
import io.github.miro93.datashare.dto.TagsUpdate;
import io.github.miro93.datashare.dto.UploadFileRequest;
import io.github.miro93.datashare.service.MyFilesService;
import io.github.miro93.datashare.service.UploadFileService;
import io.github.miro93.datashare.validation.ValidationRuntimeHints;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.ImportRuntimeHints;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@RestController
@ImportRuntimeHints(ValidationRuntimeHints.class)
@RequestMapping("/api/v1/files")
@RequiredArgsConstructor
public class FileController {

    private final UploadFileService uploadFileService;

    private final MyFilesService myFilesService;

    /**
     * Dépôt d'un fichier, avec ou sans compte : sans JWT, le fichier n'a pas de propriétaire.
     * L'identité vient du JWT validé (jamais d'un paramètre de la requête).
     * <p>
     * Chaque valeur répétée du champ {@code tags} est un tag : les valeurs sont lues brutes, sans la
     * conversion de Spring qui découperait « a,b » en deux tags.
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    FileCreated uploadFile(@Valid @ModelAttribute UploadFileRequest uploadFileRequest,
                           HttpServletRequest request,
                           @AuthenticationPrincipal Jwt jwt) throws IOException {
        final UUID keycloakId = jwt != null ? UUID.fromString(jwt.getSubject()) : null;
        final String[] tags = request.getParameterValues("tags");

        return uploadFileService.upload(uploadFileRequest, tags != null ? List.of(tags) : List.of(), keycloakId);
    }

    /**
     * Historique de l'utilisateur connecté. L'identité vient du JWT validé ; l'accès sans JWT
     * est refusé par la configuration de sécurité.
     */
    @GetMapping
    List<FileSummary> listFiles(@RequestParam(required = false) String status,
                                @RequestParam(required = false) String tag,
                                @AuthenticationPrincipal Jwt jwt) {
        return myFilesService.list(UUID.fromString(jwt.getSubject()), status, tag);
    }

    /**
     * Suppression d'un fichier de l'utilisateur connecté ; un fichier qui n'est pas le sien est inconnu (404).
     */
    @DeleteMapping("/{token}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteFile(@PathVariable String token, @AuthenticationPrincipal Jwt jwt) {
        myFilesService.delete(UUID.fromString(jwt.getSubject()), token);
    }

    /**
     * Remplace les tags d'un fichier de l'utilisateur connecté ; un fichier qui n'est pas le sien est
     * inconnu (404). Un corps sans {@code tags} retire tous les tags.
     */
    @PutMapping("/{token}/tags")
    FileSummary replaceTags(@PathVariable String token, @RequestBody TagsUpdate update,
                            @AuthenticationPrincipal Jwt jwt) {
        return myFilesService.replaceTags(UUID.fromString(jwt.getSubject()), token, update.tags());
    }

}
