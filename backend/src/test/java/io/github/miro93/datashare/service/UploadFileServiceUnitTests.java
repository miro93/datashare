package io.github.miro93.datashare.service;

import io.github.miro93.datashare.client.ClamAvClientService;
import io.github.miro93.datashare.dto.FileCreated;
import io.github.miro93.datashare.dto.UploadFileRequest;
import io.github.miro93.datashare.entity.FileData;
import io.github.miro93.datashare.entity.UserAccount;
import io.github.miro93.datashare.exception.FileUploadExceptions;
import io.github.miro93.datashare.exception.TagExceptions;
import io.github.miro93.datashare.properties.AppUploadProperties;
import io.github.miro93.datashare.repository.FileDataRepository;
import io.github.miro93.datashare.repository.TagRepository;
import io.github.miro93.datashare.repository.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.unit.DataSize;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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

    private final TagRepository tags = mock(TagRepository.class);

    // Le vrai service de tags, sur un gestionnaire de transactions simulé : on vérifie le rejeu.
    private final TagService tagService = new TagService(this.tags,
            new TransactionTemplate(mock(PlatformTransactionManager.class)));

    // Coût minimal : ces tests vérifient l'usage du hash, pas sa robustesse.
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);

    private final UploadFileService service = new UploadFileService(this.properties, this.antivirus, this.storage,
            this.files, this.users, new ContentTypeDetector(), this.passwordEncoder, this.tagService);

    private static UploadFileRequest request(String filename, byte[] content) {
        return request(filename, content, null, null);
    }

    private static UploadFileRequest request(String filename, byte[] content, String password, Integer expiresInDays) {
        return new UploadFileRequest(new MockMultipartFile("file", filename, "text/plain", content),
                password, expiresInDays);
    }

    @BeforeEach
    void storageAndDatabaseAccept() throws IOException {
        given(this.storage.sendFile(any())).willReturn("cle-s3");
        given(this.files.save(any())).willAnswer(invocation -> {
            FileData file = invocation.getArgument(0);
            file.setId(7L);
            return file;
        });
    }

    private void userIs42(UUID keycloakId) {
        given(this.users.findByKeycloakId(keycloakId))
                .willReturn(Optional.of(new UserAccount(42L, keycloakId, null, Instant.now())));
    }

    private FileData savedFile() {
        ArgumentCaptor<FileData> saved = ArgumentCaptor.forClass(FileData.class);
        verify(this.files).save(saved.capture());
        return saved.getValue();
    }

    @Test
    void anAnonymousUploadIsStoredWithTheDefaults() throws IOException {
        FileCreated created = this.service.upload(request("compte-rendu.txt", TEXT), List.of(), null);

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
        userIs42(keycloakId);

        this.service.upload(request("compte-rendu.txt", TEXT), List.of(), keycloakId);

        verify(this.users).createIfAbsent(keycloakId);
        assertThat(savedFile().getOwnerId()).isEqualTo(42L);
    }

    @Test
    void thePasswordIsStoredHashed() throws IOException {
        this.service.upload(request("compte-rendu.txt", TEXT, "secret123", null), List.of(), null);

        String hash = savedFile().getPasswordHash();
        assertThat(hash).isNotEqualTo("secret123");
        assertThat(this.passwordEncoder.matches("secret123", hash)).isTrue();
    }

    @Test
    void theRequestedLifetimeIsApplied() throws IOException {
        this.service.upload(request("compte-rendu.txt", TEXT, null, 2), List.of(), null);

        assertThat(savedFile().getExpirationDate())
                .isCloseTo(Instant.now().plus(Duration.ofDays(2)), within(Duration.ofSeconds(5)));
    }

    @Test
    void aPathInTheFileNameIsDropped() throws IOException {
        FileCreated created = this.service.upload(request("../../etc/compte-rendu.txt", TEXT), List.of(), null);

        assertThat(created.name()).isEqualTo("compte-rendu.txt");
    }

    @Test
    void aFileOverTheLimitIsRejectedBeforeAnyOtherCheck() {
        assertThatThrownBy(() -> this.service.upload(request("gros.txt", new byte[101]), List.of(), null))
                .isInstanceOf(FileUploadExceptions.TooLarge.class);

        verifyNoInteractions(this.antivirus, this.storage, this.files);
    }

    @Test
    void aBlacklistedExtensionIsRejectedWhateverItsCase() {
        assertThatThrownBy(() -> this.service.upload(request("jeu.EXE", TEXT), List.of(), null))
                .isInstanceOf(FileUploadExceptions.ForbiddenType.class);

        verifyNoInteractions(this.antivirus, this.storage, this.files);
    }

    @Test
    void anExecutableRenamedAsAnImageIsRejected() {
        assertThatThrownBy(() -> this.service.upload(request("photo.jpg", WINDOWS_EXE), List.of(), null))
                .isInstanceOf(FileUploadExceptions.ForbiddenType.class);

        verifyNoInteractions(this.antivirus, this.storage, this.files);
    }

    @Test
    void anInfectedFileIsNeverStored() {
        given(this.antivirus.scanHasMalware(any())).willReturn(true);

        assertThatThrownBy(() -> this.service.upload(request("compte-rendu.txt", TEXT), List.of(), null))
                .isInstanceOf(FileUploadExceptions.Infected.class);

        verifyNoInteractions(this.storage, this.files);
    }

    @Test
    void nothingIsStoredWhenTheAntivirusIsUnavailable() {
        given(this.antivirus.scanHasMalware(any())).willThrow(new FileUploadExceptions.AntivirusUnavailable(null));

        assertThatThrownBy(() -> this.service.upload(request("compte-rendu.txt", TEXT), List.of(), null))
                .isInstanceOf(FileUploadExceptions.AntivirusUnavailable.class);

        verifyNoInteractions(this.storage, this.files);
    }

    @Test
    void theStoredObjectIsRemovedWhenTheDatabaseRefusesTheFile() {
        willThrow(new IllegalStateException("base indisponible")).given(this.files).save(any());

        assertThatThrownBy(() -> this.service.upload(request("compte-rendu.txt", TEXT), List.of(), null))
                .isInstanceOf(IllegalStateException.class);

        verify(this.storage).deleteFile("cle-s3");
    }

    @Test
    void aSuccessfulUploadKeepsItsObject() throws IOException {
        this.service.upload(request("compte-rendu.txt", TEXT), List.of(), null);

        verify(this.storage, never()).deleteFile(any());
    }

    @Test
    void theTagsOfAConnectedUserAreLinkedToTheirNewFile() throws IOException {
        UUID keycloakId = UUID.randomUUID();
        userIs42(keycloakId);
        given(this.tags.findOrCreate(42L, "factures")).willReturn(1L);
        given(this.tags.findOrCreate(42L, "Perso")).willReturn(2L);

        this.service.upload(request("compte-rendu.txt", TEXT), List.of(" factures ", "Perso", "FACTURES"), keycloakId);

        verify(this.tags).replaceLinks(7L, List.of(1L, 2L));
    }

    @Test
    void anUploadWithoutTagsTouchesNoTag() throws IOException {
        UUID keycloakId = UUID.randomUUID();
        userIs42(keycloakId);

        this.service.upload(request("compte-rendu.txt", TEXT), List.of(" "), keycloakId);

        verifyNoInteractions(this.tags);
    }

    @Test
    void anAnonymousUploadWithTagsIsRefusedBeforeAnyCheck() {
        assertThatThrownBy(() -> this.service.upload(request("gros.txt", new byte[101]), List.of("factures"), null))
                .isInstanceOf(TagExceptions.Anonymous.class);

        verifyNoInteractions(this.antivirus, this.storage, this.files, this.users, this.tags);
    }

    @Test
    void invalidTagsAreRefusedBeforeAnyCheck() {
        assertThatThrownBy(() -> this.service.upload(request("gros.txt", new byte[101]), List.of("a,b"),
                UUID.randomUUID()))
                .isInstanceOf(TagExceptions.Invalid.class);

        verifyNoInteractions(this.antivirus, this.storage, this.files, this.users, this.tags);
    }

    @Test
    void aTagDeletedConcurrentlyMakesTheWholeSaveRunAgain() throws IOException {
        UUID keycloakId = UUID.randomUUID();
        userIs42(keycloakId);
        given(this.tags.findOrCreate(42L, "factures")).willReturn(1L);
        willThrowOnceThenSucceed();
        List<Long> idsBeforeSave = new ArrayList<>();
        willAnswer(invocation -> {
            FileData file = invocation.getArgument(0);
            idsBeforeSave.add(file.getId());
            file.setId(7L);
            return file;
        }).given(this.files).save(any());

        this.service.upload(request("compte-rendu.txt", TEXT), List.of("factures"), keycloakId);

        // La ligne annulée avec la première transaction est réinsérée, pas mise à jour.
        assertThat(idsBeforeSave).containsExactly(null, null);
        verify(this.tags, times(2)).replaceLinks(7L, List.of(1L));
        verify(this.storage, never()).deleteFile(any());
    }

    @Test
    void theStoredObjectIsRemovedWhenTheTagsCannotBeSaved() {
        UUID keycloakId = UUID.randomUUID();
        userIs42(keycloakId);
        given(this.tags.findOrCreate(anyLong(), any())).willReturn(1L);
        willThrow(new DataIntegrityViolationException("tag supprimé entre-temps",
                new SQLException("clé étrangère", "23503")))
                .given(this.tags).replaceLinks(anyLong(), any());

        assertThatThrownBy(() -> this.service.upload(request("compte-rendu.txt", TEXT), List.of("factures"),
                keycloakId))
                .isInstanceOf(DataIntegrityViolationException.class);

        verify(this.storage).deleteFile("cle-s3");
    }

    private void willThrowOnceThenSucceed() {
        willThrow(new DataIntegrityViolationException("tag supprimé entre-temps",
                new SQLException("clé étrangère", "23503")))
                .willDoNothing()
                .given(this.tags).replaceLinks(anyLong(), any());
    }

}
