package io.github.miro93.datashare.service;

import io.github.miro93.datashare.dto.DownloadInfo;
import io.github.miro93.datashare.dto.DownloadTicket;
import io.github.miro93.datashare.entity.FileData;
import io.github.miro93.datashare.exception.DownloadExceptions;
import io.github.miro93.datashare.repository.FileDataRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

import java.io.InputStream;
import java.time.Instant;
import java.util.regex.Pattern;

/**
 * Téléchargement d'un fichier par son lien (US02) : consultation, ticket, puis contenu.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class DownloadService {

    private static final Pattern TOKEN_FORMAT = Pattern.compile("^[A-Za-z0-9_-]{22}$");

    private static final String UNKNOWN_TYPE = "application/octet-stream";

    private final FileDataRepository fileDataRepository;
    private final StorageService storageService;
    private final DownloadTicketService downloadTicketService;
    private final PasswordAttemptLimiter passwordAttemptLimiter;
    private final PasswordEncoder passwordEncoder;

    /**
     * Contenu d'un fichier, à lire puis à fermer par l'appelant.
     *
     * @param size taille en octets
     */
    public record FileContent(String name, long size, InputStream stream) {
    }

    public DownloadInfo info(String token) {
        final FileData file = availableFile(token);

        return new DownloadInfo(file.getOriginalName(),
                file.getMimeType() != null ? file.getMimeType() : UNKNOWN_TYPE,
                file.getSizeInBytes(), file.getExpirationDate(), file.getPasswordHash() != null);
    }

    /**
     * @param password mot de passe saisi ; ignoré si le fichier n'est pas protégé
     * @param ip       adresse du client, pour limiter les essais de mot de passe
     */
    public DownloadTicket createTicket(String token, String password, String ip) {
        final FileData file = availableFile(token);

        if (file.getPasswordHash() != null) {
            if (!StringUtils.hasLength(password)) {
                throw new DownloadExceptions.PasswordRequired();
            }
            // Avant la vérification : BCrypt est coûteux, on ne le calcule pas pour un client bloqué.
            passwordAttemptLimiter.beforeAttempt(ip, token);
            if (!passwordEncoder.matches(password, file.getPasswordHash())) {
                throw new DownloadExceptions.WrongPassword();
            }
            passwordAttemptLimiter.attemptSucceeded(ip, token);
        }

        return downloadTicketService.issue(token);
    }

    public FileContent content(String token, String ticket) {
        final FileData file = availableFile(token);

        if (!downloadTicketService.consume(ticket, token)) {
            throw new DownloadExceptions.InvalidTicket();
        }

        try {
            return new FileContent(file.getOriginalName(), file.getSizeInBytes(),
                    storageService.openFile(file.getStorageKey()));
        } catch (NoSuchKeyException e) {
            // La ligne existe mais plus son contenu : pour le destinataire, le fichier n'est plus disponible.
            log.error("File {} has no object in storage", file.getId(), e);
            throw new DownloadExceptions.ExpiredLink();
        }
    }

    /**
     * @throws DownloadExceptions.UnknownLink si aucun fichier ne porte ce jeton
     * @throws DownloadExceptions.ExpiredLink si le lien a expiré, même si la purge n'est pas encore passée
     */
    private FileData availableFile(String token) {
        // Un jeton mal formé ne peut désigner aucun fichier : inutile d'interroger la base.
        if (token == null || !TOKEN_FORMAT.matcher(token).matches()) {
            throw new DownloadExceptions.UnknownLink();
        }
        final FileData file = fileDataRepository.findByToken(token).orElseThrow(DownloadExceptions.UnknownLink::new);
        if (file.getPurgeDataDate() != null || !file.getExpirationDate().isAfter(Instant.now())) {
            throw new DownloadExceptions.ExpiredLink();
        }
        return file;
    }

}
