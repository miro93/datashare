package io.github.miro93.datashare.controller;

import io.github.miro93.datashare.service.MyFilesService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tags")
@RequiredArgsConstructor
public class TagController {

    private final MyFilesService myFilesService;

    /**
     * Tags de l'utilisateur connecté, triés sans tenir compte de la casse. L'identité vient du JWT validé ;
     * l'accès sans JWT est refusé par la configuration de sécurité.
     */
    @GetMapping
    List<String> listTags(@AuthenticationPrincipal Jwt jwt) {
        return myFilesService.tags(UUID.fromString(jwt.getSubject()));
    }

}
