package io.github.miro93.datashare.controller;

import io.github.miro93.datashare.dto.Profile;
import io.github.miro93.datashare.entity.UserAccount;
import io.github.miro93.datashare.repository.UserAccountRepository;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/me")
class ProfileController {

    private final UserAccountRepository users;

    ProfileController(UserAccountRepository users) {
        this.users = users;
    }

    /**
     * L'identité vient du JWT validé (jamais d'un paramètre de la requête).
     */
    @GetMapping
    Profile me(@AuthenticationPrincipal Jwt jwt) {
        UUID keycloakId = UUID.fromString(jwt.getSubject());
        this.users.createIfAbsent(keycloakId);
        UserAccount user = this.users.findByKeycloakId(keycloakId).orElseThrow();
        return new Profile(keycloakId, jwt.getClaimAsString("email"), jwt.getClaimAsString("given_name"),
                jwt.getClaimAsString("family_name"), user.avatarKey() != null);
    }

}
