package io.github.miro93.datashare.service;

import io.github.miro93.datashare.client.ClamAvClientService;
import io.github.miro93.datashare.dto.FileCreated;
import io.github.miro93.datashare.dto.UploadFileRequest;
import io.github.miro93.datashare.entity.FileData;
import io.github.miro93.datashare.entity.UserAccount;
import io.github.miro93.datashare.exception.FileUploadExceptions;
import io.github.miro93.datashare.properties.AppUploadProperties;
import io.github.miro93.datashare.repository.FileDataRepository;
import io.github.miro93.datashare.repository.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.util.unit.DataSize;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class UploadFileServiceUnitTests {

    private static final byte[] TEXT = "Bonjour, voici le compte rendu.".getBytes(StandardCharsets.UTF_8);

    private static final byte[] WINDOWS_EXE = {0x4D, 0x5A, (byte) 0x90, 0x00, 0x03, 0x00, 0x00, 0x00};

    private final AppUploadProperties properties = new AppUploadProperties(
            Set.of("exe", "bat"), Set.of("application/x-msdownload"), DataSize.ofBytes(100), "https://datashare.test");

    private final ClamAvClientService antivirus = mock(ClamAvClientService.class);

    private final StorageService storage = mock(StorageService.class);

    private final FileDataRepository files = mock(FileDataRepository.class);

    private final UserAccountRepository users = mock(UserAccountRepository.class);

    // Coût minimal : ces tests vérifient l'usage du hash, pas sa robustesse.
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);

    private final UploadFileService service = new UploadFileService(this.properties, this.antivirus, this.storage,
            this.files, this.users, new ContentTypeDetector(), this.passwordEncoder);

    private static UploadFileRequest request(String filename, byte[] content) {
        return request(filename, content, null, null);
    }

    private static UploadFileRequest request(String filename, byte[] content, String password, Integer expiresInDays) {
        return new UploadFileRequest(new MockMultipartFile("file", filename, "text/plain", content),
                password, expiresInDays, null);
    }

    @BeforeEach
    void storageAndDatabaseAccept() throws IOException {
        given(this.storage.sendFile(any())).willReturn("cle-s3");
        given(this.files.save(any())).willAnswer(invocation -> invocation.getArgument(0));
    }

    private FileData savedFile() {
        ArgumentCaptor<FileData> saved = ArgumentCaptor.forClass(FileData.class);
        verify(this.files).save(saved.capture());
        return saved.getValue();
    }

    @Test
    void anAnonymousUploadIsStoredWithTheDefaults() throws IOException {
        FileCreated created = this.service.upload(request("compte-rendu.txt", TEXT), null);

        FileData saved = savedFile();
        assertThat(saved.getToken()).matches("^[A-Za-z0-9_-]{22}$");
        assertThat(saved.getOriginalName()).isEqualTo("compte-rendu.txt");
        assertThat(saved.getMimeType()).isEqualTo("text/plain");
        assertThat(saved.getSizeInBytes()).isEqualTo(TEXT.length);
        assertThat(saved.getStorageKey()).isEqualTo("cle-s3");
        assertThat(saved.getPasswordHash()).isNull();
        assertThat(saved.getOwnerId()).isNull();
        assertThat(saved.getPurgeDataDate()).isNull();
        assertThat(saved.getExpirationDate())
                .isCloseTo(Instant.now().plus(Duration.ofDays(7)), within(Duration.ofSeconds(5)));
        verifyNoInteractions(this.users);

        assertThat(created).isEqualTo(new FileCreated(saved.getToken(), "https://datashare.test/" + saved.getToken(),
                "compte-rendu.txt", TEXT.length, saved.getExpirationDate()));
    }

    @Test
    void theFileOfAConnectedUserBelongsToThem() throws IOException {
        UUID keycloakId = UUID.randomUUID();
        given(this.users.findByKeycloakId(keycloakId))
                .willReturn(Optional.of(new UserAccount(42L, keycloakId, null, Instant.now())));

        this.service.upload(request("compte-rendu.txt", TEXT), keycloakId);

        verify(this.users).createIfAbsent(keycloakId);
        assertThat(savedFile().getOwnerId()).isEqualTo(42L);
    }

    @Test
    void thePasswordIsStoredHashed() throws IOException {
        this.service.upload(request("compte-rendu.txt", TEXT, "secret123", null), null);

        String hash = savedFile().getPasswordHash();
        assertThat(hash).isNotEqualTo("secret123");
        assertThat(this.passwordEncoder.matches("secret123", hash)).isTrue();
    }

    @Test
    void theRequestedLifetimeIsApplied() throws IOException {
        this.service.upload(request("compte-rendu.txt", TEXT, null, 2), null);

        assertThat(savedFile().getExpirationDate())
                .isCloseTo(Instant.now().plus(Duration.ofDays(2)), within(Duration.ofSeconds(5)));
    }

    @Test
    void aPathInTheFileNameIsDropped() throws IOException {
        FileCreated created = this.service.upload(request("../../etc/compte-rendu.txt", TEXT), null);

        assertThat(created.name()).isEqualTo("compte-rendu.txt");
    }

    @Test
    void aFileOverTheLimitIsRejectedBeforeAnyOtherCheck() {
        assertThatThrownBy(() -> this.service.upload(request("gros.txt", new byte[101]), null))
                .isInstanceOf(FileUploadExceptions.TooLarge.class);

        verifyNoInteractions(this.antivirus, this.storage, this.files);
    }

    @Test
    void aBlacklistedExtensionIsRejectedWhateverItsCase() {
        assertThatThrownBy(() -> this.service.upload(request("jeu.EXE", TEXT), null))
                .isInstanceOf(FileUploadExceptions.ForbiddenType.class);

        verifyNoInteractions(this.antivirus, this.storage, this.files);
    }

    @Test
    void anExecutableRenamedAsAnImageIsRejected() {
        assertThatThrownBy(() -> this.service.upload(request("photo.jpg", WINDOWS_EXE), null))
                .isInstanceOf(FileUploadExceptions.ForbiddenType.class);

        verifyNoInteractions(this.antivirus, this.storage, this.files);
    }

    @Test
    void anInfectedFileIsNeverStored() {
        given(this.antivirus.scanHasMalware(any())).willReturn(true);

        assertThatThrownBy(() -> this.service.upload(request("compte-rendu.txt", TEXT), null))
                .isInstanceOf(FileUploadExceptions.Infected.class);

        verifyNoInteractions(this.storage, this.files);
    }

    @Test
    void nothingIsStoredWhenTheAntivirusIsUnavailable() {
        given(this.antivirus.scanHasMalware(any())).willThrow(new FileUploadExceptions.AntivirusUnavailable(null));

        assertThatThrownBy(() -> this.service.upload(request("compte-rendu.txt", TEXT), null))
                .isInstanceOf(FileUploadExceptions.AntivirusUnavailable.class);

        verifyNoInteractions(this.storage, this.files);
    }

    @Test
    void theStoredObjectIsRemovedWhenTheDatabaseRefusesTheFile() {
        given(this.files.save(any())).willThrow(new IllegalStateException("base indisponible"));

        assertThatThrownBy(() -> this.service.upload(request("compte-rendu.txt", TEXT), null))
                .isInstanceOf(IllegalStateException.class);

        verify(this.storage).deleteFile("cle-s3");
    }

    @Test
    void aSuccessfulUploadKeepsItsObject() throws IOException {
        this.service.upload(request("compte-rendu.txt", TEXT), null);

        verify(this.storage, never()).deleteFile(any());
    }

}
