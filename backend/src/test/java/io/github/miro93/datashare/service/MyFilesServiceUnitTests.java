package io.github.miro93.datashare.service;

import io.github.miro93.datashare.dto.FileSummary;
import io.github.miro93.datashare.entity.FileData;
import io.github.miro93.datashare.entity.UserAccount;
import io.github.miro93.datashare.exception.MyFilesExceptions;
import io.github.miro93.datashare.properties.AppUploadProperties;
import io.github.miro93.datashare.repository.FileDataRepository;
import io.github.miro93.datashare.repository.UserAccountRepository;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class MyFilesServiceUnitTests {

    private static final Instant NOW = Instant.parse("2026-12-04T12:00:00Z");

    private static final UUID KEYCLOAK_ID = UUID.randomUUID();

    private final FileDataRepository files = mock(FileDataRepository.class);

    private final UserAccountRepository users = mock(UserAccountRepository.class);

    private final AppUploadProperties properties = new AppUploadProperties(
            Set.of(), Set.of(), DataSize.ofBytes(100), "https://localhost");

    private final MyFilesService service = new MyFilesService(this.files, this.users, this.properties,
            Clock.fixed(NOW, ZoneOffset.UTC));

    private static FileData file(String token, Instant expiresAt, String passwordHash) {
        return FileData.builder().id(1L).token(token).originalName(token + ".txt").sizeInBytes(10L)
                .storageKey("secret-" + token).passwordHash(passwordHash)
                .sentDate(NOW.minusSeconds(3600)).expirationDate(expiresAt).ownerId(7L).build();
    }

    private void ownerHas(FileData... owned) {
        given(this.users.findByKeycloakId(KEYCLOAK_ID))
                .willReturn(Optional.of(new UserAccount(7L, KEYCLOAK_ID, null, NOW)));
        given(this.files.findByOwnerIdOrderBySentDateDesc(7L)).willReturn(List.of(owned));
    }

    @Test
    void listsActiveFilesByDefault() {
        ownerHas(file("live", NOW.plusSeconds(1), null), file("dead", NOW.minusSeconds(1), null));

        List<FileSummary> result = this.service.list(KEYCLOAK_ID, null);

        assertThat(result).extracting(FileSummary::token).containsExactly("live");
        assertThat(result.get(0).status()).isEqualTo("active");
    }

    @Test
    void anExpiryEqualToNowIsExpired() {
        ownerHas(file("edge", NOW, null));

        List<FileSummary> result = this.service.list(KEYCLOAK_ID, "all");

        assertThat(result).singleElement().satisfies(summary -> {
            assertThat(summary.status()).isEqualTo("expired");
            assertThat(summary.downloadUrl()).isNull();
        });
    }

    @Test
    void allReturnsBothInRepositoryOrder() {
        ownerHas(file("dead", NOW.minusSeconds(1), null), file("live", NOW.plusSeconds(1), null),
                file("dead2", NOW.minusSeconds(5), null));

        assertThat(this.service.list(KEYCLOAK_ID, "all")).extracting(FileSummary::token)
                .containsExactly("dead", "live", "dead2");
    }

    @Test
    void expiredReturnsOnlyExpired() {
        ownerHas(file("dead", NOW.minusSeconds(1), null), file("live", NOW.plusSeconds(1), null));

        assertThat(this.service.list(KEYCLOAK_ID, "expired")).extracting(FileSummary::token)
                .containsExactly("dead");
    }

    @Test
    void activeFileHasDownloadUrl() {
        ownerHas(file("live", NOW.plusSeconds(1), "$2a$hash"));

        FileSummary summary = this.service.list(KEYCLOAK_ID, "active").get(0);

        assertThat(summary.downloadUrl()).isEqualTo("https://localhost/live");
        assertThat(summary.passwordProtected()).isTrue();
        assertThat(summary.name()).isEqualTo("live.txt");
        assertThat(summary.size()).isEqualTo(10L);
    }

    @Test
    void tagsAreAlwaysEmpty() {
        ownerHas(file("live", NOW.plusSeconds(1), null));

        assertThat(this.service.list(KEYCLOAK_ID, null).get(0).tags()).isEmpty();
    }

    @Test
    void unknownUserGetsAnEmptyListWithoutCreatingAnAccount() {
        given(this.users.findByKeycloakId(KEYCLOAK_ID)).willReturn(Optional.empty());

        assertThat(this.service.list(KEYCLOAK_ID, null)).isEmpty();

        verify(this.users, never()).createIfAbsent(any());
    }

    @Test
    void anUnknownStatusIsRejected() {
        assertThatThrownBy(() -> this.service.list(KEYCLOAK_ID, "recent"))
                .isInstanceOf(MyFilesExceptions.InvalidStatus.class);
    }

}
