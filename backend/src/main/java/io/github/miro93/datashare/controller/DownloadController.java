package io.github.miro93.datashare.controller;

import io.github.miro93.datashare.dto.DownloadInfo;
import io.github.miro93.datashare.dto.DownloadTicket;
import io.github.miro93.datashare.dto.TicketRequest;
import io.github.miro93.datashare.service.DownloadService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

/**
 * Téléchargement par lien (US02). Ces endpoints sont publics : le jeton du lien, imprévisible,
 * tient lieu de droit d'accès.
 */
@RestController
@RequestMapping("/api/v1/downloads/{token}")
@RequiredArgsConstructor
public class DownloadController {

    private final DownloadService downloadService;

    @GetMapping
    DownloadInfo info(@PathVariable String token) {
        return downloadService.info(token);
    }

    @PostMapping("/tickets")
    @ResponseStatus(HttpStatus.CREATED)
    DownloadTicket createTicket(@PathVariable String token,
                                @Valid @RequestBody(required = false) TicketRequest ticketRequest,
                                HttpServletRequest request) {
        final String password = ticketRequest != null ? ticketRequest.password() : null;

        // getRemoteAddr() est l'adresse du client réel (voir RateLimitFilter).
        return downloadService.createTicket(token, password, request.getRemoteAddr());
    }

    @GetMapping("/content")
    ResponseEntity<InputStreamResource> content(@PathVariable String token,
                                                @RequestParam(required = false) String ticket) {
        final DownloadService.FileContent content = downloadService.content(token, ticket);

        return ResponseEntity.ok()
                // Toujours un téléchargement, jamais un affichage : le type réel du fichier n'est pas
                // renvoyé, sinon une page HTML déposée par un attaquant s'ouvrirait sur notre domaine.
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(content.size())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(content.name(), StandardCharsets.UTF_8)
                        .build()
                        .toString())
                .body(new InputStreamResource(content.stream()));
    }

}
