package io.github.miro93.datashare.service;

import io.github.miro93.datashare.dto.DownloadInfo;
import io.github.miro93.datashare.dto.DownloadTicket;
import io.github.miro93.datashare.entity.FileData;
import io.github.miro93.datashare.exception.DownloadExceptions;
import io.github.miro93.datashare.repository.FileDataRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class DownloadServiceUnitTests {

    private static final String TOKEN = "Xk3f9aQ2LmZp7RtVw0YbNg";

    private static final String IP = "203.0.113.7";

    private final FileDataRepository files = mock(FileDataRepository.class);

    private final StorageService storage = mock(StorageService.class);

    private final DownloadTicketService tickets = mock(DownloadTicketService.class);

    private final PasswordAttemptLimiter limiter = mock(PasswordAttemptLimiter.class);

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);

    private final DownloadService service = new DownloadService(this.files, this.storage, this.tickets,
            this.limiter, this.passwordEncoder);

    private final Instant expiration = Instant.now().plus(Duration.ofDays(3));

    private FileData.FileDataBuilder file() {
        return FileData.builder()
                .id(42L)
                .token(TOKEN)
                .originalName("compte-rendu.txt")
                .mimeType("text/plain")
                .sizeInBytes(31L)
                .storageKey("cle-s3")
                .expirationDate(this.expiration);
    }

    private void stored(FileData file) {
        given(this.files.findByToken(TOKEN)).willReturn(Optional.of(file));
    }

    @Test
    void theMetadataOfAValidLinkAreReturned() {
        stored(file().build());

        assertThat(this.service.info(TOKEN))
                .isEqualTo(new DownloadInfo("compte-rendu.txt", "text/plain", 31L, this.expiration, false));
    }

    @Test
    void aProtectedFileIsAnnouncedWithoutRevealingItsHash() {
        stored(file().passwordHash(this.passwordEncoder.encode("secret123")).build());

        assertThat(this.service.info(TOKEN).passwordProtected()).isTrue();
    }

    @Test
    void anUnknownLinkIsReported() {
        given(this.files.findByToken(TOKEN)).willReturn(Optional.empty());

        assertThatThrownBy(() -> this.service.info(TOKEN)).isInstanceOf(DownloadExceptions.UnknownLink.class);
    }

    @Test
    void aMalformedTokenIsAnUnknownLinkAndNeverReachesTheDatabase() {
        assertThatThrownBy(() -> this.service.info("pas un jeton")).isInstanceOf(DownloadExceptions.UnknownLink.class);
        assertThatThrownBy(() -> this.service.info(null)).isInstanceOf(DownloadExceptions.UnknownLink.class);

        verifyNoInteractions(this.files);
    }

    @Test
    void anExpiredLinkIsReportedEvenBeforeThePurge() {
        stored(file().expirationDate(Instant.now().minusSeconds(1)).build());

        assertThatThrownBy(() -> this.service.info(TOKEN)).isInstanceOf(DownloadExceptions.ExpiredLink.class);
        assertThatThrownBy(() -> this.service.createTicket(TOKEN, null, IP))
                .isInstanceOf(DownloadExceptions.ExpiredLink.class);
        assertThatThrownBy(() -> this.service.content(TOKEN, "ticket"))
                .isInstanceOf(DownloadExceptions.ExpiredLink.class);
    }

    @Test
    void aFileWhoseContentWasPurgedIsExpired() {
        stored(file().purgeDataDate(Instant.now()).build());

        assertThatThrownBy(() -> this.service.info(TOKEN)).isInstanceOf(DownloadExceptions.ExpiredLink.class);
    }

    @Test
    void anUnprotectedFileGetsATicketWithoutPassword() {
        stored(file().build());
        DownloadTicket ticket = new DownloadTicket("ticket", Instant.now());
        given(this.tickets.issue(TOKEN)).willReturn(ticket);

        assertThat(this.service.createTicket(TOKEN, null, IP)).isEqualTo(ticket);
        // Un mot de passe envoyé pour rien est ignoré.
        assertThat(this.service.createTicket(TOKEN, "inutile", IP)).isEqualTo(ticket);
        verifyNoInteractions(this.limiter);
    }

    @Test
    void aProtectedFileRequiresThePassword() {
        stored(file().passwordHash(this.passwordEncoder.encode("secret123")).build());

        assertThatThrownBy(() -> this.service.createTicket(TOKEN, null, IP))
                .isInstanceOf(DownloadExceptions.PasswordRequired.class);
        assertThatThrownBy(() -> this.service.createTicket(TOKEN, "", IP))
                .isInstanceOf(DownloadExceptions.PasswordRequired.class);

        // Un oubli n'est pas un essai de mot de passe.
        verifyNoInteractions(this.limiter, this.tickets);
    }

    @Test
    void aWrongPasswordGetsNoTicketAndCountsAsAFailure() {
        stored(file().passwordHash(this.passwordEncoder.encode("secret123")).build());

        assertThatThrownBy(() -> this.service.createTicket(TOKEN, "mauvais1", IP))
                .isInstanceOf(DownloadExceptions.WrongPassword.class);

        verify(this.limiter).beforeAttempt(IP, TOKEN);
        verify(this.limiter, never()).attemptSucceeded(any(), any());
        verifyNoInteractions(this.tickets);
    }

    @Test
    void theRightPasswordGetsATicketAndDoesNotCountAsAFailure() {
        stored(file().passwordHash(this.passwordEncoder.encode("secret123")).build());
        DownloadTicket ticket = new DownloadTicket("ticket", Instant.now());
        given(this.tickets.issue(TOKEN)).willReturn(ticket);

        assertThat(this.service.createTicket(TOKEN, "secret123", IP)).isEqualTo(ticket);

        verify(this.limiter).beforeAttempt(IP, TOKEN);
        verify(this.limiter).attemptSucceeded(IP, TOKEN);
    }

    @Test
    void thePasswordIsNotEvenCheckedOnceTheAttemptsAreUsedUp() {
        stored(file().passwordHash(this.passwordEncoder.encode("secret123")).build());
        doThrow(new DownloadExceptions.TooManyAttempts(60)).when(this.limiter).beforeAttempt(IP, TOKEN);

        assertThatThrownBy(() -> this.service.createTicket(TOKEN, "secret123", IP))
                .isInstanceOf(DownloadExceptions.TooManyAttempts.class);

        verifyNoInteractions(this.tickets);
    }

    @Test
    void theContentIsReturnedInExchangeForAValidTicket() throws IOException {
        stored(file().build());
        given(this.tickets.consume("ticket", TOKEN)).willReturn(true);
        given(this.storage.openFile("cle-s3")).willReturn(new ByteArrayInputStream(new byte[]{1, 2, 3}));

        DownloadService.FileContent content = this.service.content(TOKEN, "ticket");

        assertThat(content.name()).isEqualTo("compte-rendu.txt");
        assertThat(content.size()).isEqualTo(31L);
        assertThat(content.stream().readAllBytes()).containsExactly(1, 2, 3);
    }

    @Test
    void nothingIsReadFromStorageWithoutAValidTicket() {
        stored(file().build());
        given(this.tickets.consume("ticket", TOKEN)).willReturn(false);

        assertThatThrownBy(() -> this.service.content(TOKEN, "ticket"))
                .isInstanceOf(DownloadExceptions.InvalidTicket.class);

        verifyNoInteractions(this.storage);
    }

    @Test
    void aFileMissingFromStorageIsReportedAsExpired() {
        stored(file().build());
        given(this.tickets.consume("ticket", TOKEN)).willReturn(true);
        given(this.storage.openFile("cle-s3")).willThrow(NoSuchKeyException.builder().message("absent").build());

        assertThatThrownBy(() -> this.service.content(TOKEN, "ticket"))
                .isInstanceOf(DownloadExceptions.ExpiredLink.class);
    }

}
