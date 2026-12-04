package io.github.miro93.datashare.service;

import io.github.miro93.datashare.client.ClamAvClientService;
import io.github.miro93.datashare.dto.FileCreated;
import io.github.miro93.datashare.dto.UploadFileRequest;
import io.github.miro93.datashare.entity.FileData;
import io.github.miro93.datashare.exception.FileUploadExceptions;
import io.github.miro93.datashare.exception.TagExceptions;
import io.github.miro93.datashare.properties.AppUploadProperties;
import io.github.miro93.datashare.repository.FileDataRepository;
import io.github.miro93.datashare.repository.UserAccountRepository;
import io.github.miro93.datashare.util.TagLabels;
import io.github.miro93.datashare.util.TokenGenerator;
import io.github.miro93.datashare.util.UploadFileUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
public class UploadFileService {

    private static final int DEFAULT_EXPIRATION_DAYS = 7;

    private final AppUploadProperties appUploadProperties;
    private final ClamAvClientService clamAvClientService;
    private final StorageService storageService;
    private final FileDataRepository fileDataRepository;
    private final UserAccountRepository userAccountRepository;
    private final ContentTypeDetector contentTypeDetector;
    private final PasswordEncoder passwordEncoder;
    private final TagService tagService;

    /**
     * Contrôle puis stocke un fichier. Les tags sont contrôlés d'abord, puis les contrôles suivent
     * l'ordre du contrat (taille, extension, type réel, antivirus) ; le fichier n'est stocké que
     * s'il les passe tous.
     *
     * @param rawTags    valeurs du champ {@code tags} telles qu'envoyées, liste vide si absent
     * @param keycloakId identifiant du déposant, absent pour un dépôt anonyme
     */
    public FileCreated upload(UploadFileRequest request, List<String> rawTags, UUID keycloakId) throws IOException {
        final List<String> tagLabels = tagLabels(rawTags, keycloakId);
        final MultipartFile file = request.file();
        final String filename = UploadFileUtils.safeFilename(file.getOriginalFilename());
        final long size = file.getSize();
        log.debug("Uploading a file of {} bytes", size);

        if (UploadFileUtils.isMaxSizeExceeded(DataSize.ofBytes(size), appUploadProperties.maxFileSize())) {
            throw new FileUploadExceptions.TooLarge(UploadFileUtils.readable(appUploadProperties.maxFileSize()));
        }

        final String filenameExtension = StringUtils.getFilenameExtension(filename);
        if (UploadFileUtils.isExtensionNotAllowed(appUploadProperties.notAllowedExtensions(), filenameExtension)) {
            throw new FileUploadExceptions.ForbiddenType();
        }

        final String contentType = detectContentType(file, filename);
        log.debug("Detected content type {}", contentType);
        if (contentTypeDetector.isOneOf(contentType, appUploadProperties.notAllowedContentTypes())) {
            throw new FileUploadExceptions.ForbiddenType();
        }

        if (hasMalware(file)) {
            throw new FileUploadExceptions.Infected();
        }

        final Instant now = Instant.now();
        final int expirationDays = request.expiresInDays() != null ? request.expiresInDays() : DEFAULT_EXPIRATION_DAYS;
        final FileData fileData = FileData.builder()
                .token(TokenGenerator.newToken())
                .originalName(filename)
                .mimeType(contentType)
                .sizeInBytes(size)
                .passwordHash(request.password() != null ? passwordEncoder.encode(request.password()) : null)
                .sentDate(now)
                .expirationDate(now.plus(Duration.ofDays(expirationDays)))
                .ownerId(ownerId(keycloakId))
                .build();

        fileData.setStorageKey(storageService.sendFile(file));
        try {
            tagService.inTransactionWithRetry(() -> saveWithTags(fileData, tagLabels));
        } catch (RuntimeException e) {
            // Sans ligne en base, l'objet resterait dans S3 sans que rien ne permette de le retrouver.
            deleteStoredObject(fileData.getStorageKey());
            throw e;
        }

        return new FileCreated(fileData.getToken(), appUploadProperties.downloadBaseUrl() + "/" + fileData.getToken(),
                filename, size, fileData.getExpirationDate());
    }

    /**
     * Tags nettoyés ; refusés pour un dépôt anonyme dès qu'une valeur n'est pas vide.
     */
    private static List<String> tagLabels(List<String> rawTags, UUID keycloakId) {
        if (keycloakId == null) {
            if (rawTags.stream().anyMatch(tag -> tag != null && !tag.isBlank())) {
                throw new TagExceptions.Anonymous();
            }
            return List.of();
        }
        return TagLabels.clean(rawTags);
    }

    /**
     * Enregistre la ligne du fichier puis ses tags. Peut être rejoué : la ligne annulée par un premier
     * essai est réinsérée, pas mise à jour.
     */
    private FileData saveWithTags(FileData fileData, List<String> tagLabels) {
        fileData.setId(null);
        final FileData saved = fileDataRepository.save(fileData);
        if (!tagLabels.isEmpty()) {
            tagService.applyTags(saved.getOwnerId(), saved.getId(), tagLabels);
        }
        return saved;
    }

    private String detectContentType(MultipartFile file, String filename) throws IOException {
        try (InputStream content = file.getInputStream()) {
            return contentTypeDetector.detect(content, filename);
        }
    }

    private boolean hasMalware(MultipartFile file) throws IOException {
        try (InputStream content = file.getInputStream()) {
            return clamAvClientService.scanHasMalware(content);
        }
    }

    /** Clé interne du déposant, créé à son premier passage ; absente pour un dépôt anonyme. */
    private Long ownerId(UUID keycloakId) {
        if (keycloakId == null) {
            return null;
        }
        userAccountRepository.createIfAbsent(keycloakId);
        return userAccountRepository.findByKeycloakId(keycloakId).orElseThrow().id();
    }

    private void deleteStoredObject(String storageKey) {
        try {
            storageService.deleteFile(storageKey);
        } catch (RuntimeException e) {
            log.error("Orphan object left in storage: {}", storageKey, e);
        }
    }

}
