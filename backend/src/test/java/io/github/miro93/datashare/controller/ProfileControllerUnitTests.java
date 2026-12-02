package io.github.miro93.datashare.controller;

import io.github.miro93.datashare.dto.Profile;
import io.github.miro93.datashare.entity.UserAccount;
import io.github.miro93.datashare.repository.UserAccountRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class ProfileControllerUnitTests {

    private final UserAccountRepository users = mock(UserAccountRepository.class);

    private final ProfileController controller = new ProfileController(this.users);

    private static Jwt.Builder token(UUID keycloakId) {
        return Jwt.withTokenValue("jeton").header("alg", "none").subject(keycloakId.toString());
    }

    @Test
    void theProfileIsBuiltFromTheTokenAndTheUserIsCreatedIfAbsent() {
        UUID keycloakId = UUID.randomUUID();
        given(this.users.findByKeycloakId(keycloakId))
                .willReturn(Optional.of(new UserAccount(42L, keycloakId, null, Instant.now())));

        Profile profile = this.controller.me(token(keycloakId).claim("email", "claire@example.org")
                .claim("given_name", "Claire")
                .claim("family_name", "Marie")
                .build());

        verify(this.users).createIfAbsent(keycloakId);
        assertThat(profile).isEqualTo(new Profile(keycloakId, "claire@example.org", "Claire", "Marie", false));
    }

    @Test
    void theInternalDatabaseKeyIsNeverExposed() {
        UUID keycloakId = UUID.randomUUID();
        given(this.users.findByKeycloakId(keycloakId))
                .willReturn(Optional.of(new UserAccount(42L, keycloakId, null, Instant.now())));

        Profile profile = this.controller.me(token(keycloakId).claim("email", "claire@example.org").build());

        // Le seul identifiant du profil est celui de Keycloak ; aucun champ ne porte la clé 42.
        assertThat(profile.id()).isEqualTo(keycloakId);
        assertThat(Profile.class.getRecordComponents()).extracting("type").doesNotContain(Long.class, long.class);
    }

    @Test
    void hasAvatarIsTrueWhenAnAvatarIsStored() {
        UUID keycloakId = UUID.randomUUID();
        given(this.users.findByKeycloakId(keycloakId))
                .willReturn(Optional.of(new UserAccount(7L, keycloakId, "avatars/7.png", Instant.now())));

        assertThat(this.controller.me(token(keycloakId).claim("email", "a@example.org").build()).hasAvatar())
                .isTrue();
    }

}
