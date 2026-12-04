package io.github.miro93.datashare.service;

import io.github.miro93.datashare.dto.FileSummary;
import io.github.miro93.datashare.entity.FileData;
import io.github.miro93.datashare.entity.UserAccount;
import io.github.miro93.datashare.exception.MyFilesExceptions;
import io.github.miro93.datashare.exception.TagExceptions;
import io.github.miro93.datashare.properties.AppUploadProperties;
import io.github.miro93.datashare.repository.FileDataRepository;
import io.github.miro93.datashare.repository.PendingDeletionRepository;
import io.github.miro93.datashare.repository.TagRepository;
import io.github.miro93.datashare.repository.UserAccountRepository;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.unit.DataSize;
import software.amazon.awssdk.core.exception.SdkClientException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class MyFilesServiceUnitTests {

    private static final Instant NOW = Instant.parse("2026-12-04T12:00:00Z");

    private static final UUID KEYCLOAK_ID = UUID.randomUUID();

    private final FileDataRepository files = mock(FileDataRepository.class);

    private final UserAccountRepository users = mock(UserAccountRepository.class);

    private final AppUploadProperties properties = new AppUploadProperties(
            Set.of(), Set.of(), DataSize.ofBytes(100), "https://localhost");

    private final StorageService storage = mock(StorageService.class);

    private final PendingDeletionRepository pendingDeletions = mock(PendingDeletionRepository.class);

    private final TagRepository tags = mock(TagRepository.class);

    private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);

    private final TransactionTemplate transaction = new TransactionTemplate(this.transactionManager);

    private final MyFilesService service = new MyFilesService(this.files, this.users, this.properties,
            this.storage, this.pendingDeletions, this.tags, new TagService(this.tags, this.transaction), this.transaction, Clock.fixed(NOW, ZoneOffset.UTC));

    private static FileData file(String token, Instant expiresAt, String passwordHash) {
        return FileData.builder().id(1L).token(token).originalName(token + ".txt").sizeInBytes(10L)
                .storageKey("secret-" + token).passwordHash(passwordHash)
                .sentDate(NOW.minusSeconds(3600)).expirationDate(expiresAt).ownerId(7L).build();
    }

    private static FileData fileOwnedBy(String token, Long ownerId) {
        return FileData.builder().id(2L).token(token).originalName(token + ".txt").sizeInBytes(10L)
                .storageKey("secret-" + token).sentDate(NOW.minusSeconds(3600))
                .expirationDate(NOW.plusSeconds(1)).ownerId(ownerId).build();
    }

    private void ownerHas(FileData... owned) {
        given(this.users.findByKeycloakId(KEYCLOAK_ID))
                .willReturn(Optional.of(new UserAccount(7L, KEYCLOAK_ID, null, NOW)));
        given(this.files.findByOwnerIdOrderBySentDateDescIdDesc(7L)).willReturn(List.of(owned));
    }

    @Test
    void listsActiveFilesByDefault() {
        ownerHas(file("live", NOW.plusSeconds(1), null), file("dead", NOW.minusSeconds(1), null));

        List<FileSummary> result = this.service.list(KEYCLOAK_ID, null, null);

        assertThat(result).extracting(FileSummary::token).containsExactly("live");
        assertThat(result.get(0).status()).isEqualTo("active");
    }

    @Test
    void anExpiryEqualToNowIsExpired() {
        ownerHas(file("edge", NOW, null));

        List<FileSummary> result = this.service.list(KEYCLOAK_ID, "all", null);

        assertThat(result).singleElement().satisfies(summary -> {
            assertThat(summary.status()).isEqualTo("expired");
            assertThat(summary.downloadUrl()).isNull();
        });
    }

    @Test
    void allReturnsBothInRepositoryOrder() {
        ownerHas(file("dead", NOW.minusSeconds(1), null), file("live", NOW.plusSeconds(1), null),
                file("dead2", NOW.minusSeconds(5), null));

        assertThat(this.service.list(KEYCLOAK_ID, "all", null)).extracting(FileSummary::token)
                .containsExactly("dead", "live", "dead2");
    }

    @Test
    void expiredReturnsOnlyExpired() {
        ownerHas(file("dead", NOW.minusSeconds(1), null), file("live", NOW.plusSeconds(1), null));

        assertThat(this.service.list(KEYCLOAK_ID, "expired", null)).extracting(FileSummary::token)
                .containsExactly("dead");
    }

    @Test
    void activeFileHasDownloadUrl() {
        ownerHas(file("live", NOW.plusSeconds(1), "$2a$hash"));

        FileSummary summary = this.service.list(KEYCLOAK_ID, "active", null).get(0);

        assertThat(summary.downloadUrl()).isEqualTo("https://localhost/live");
        assertThat(summary.passwordProtected()).isTrue();
        assertThat(summary.name()).isEqualTo("live.txt");
        assertThat(summary.size()).isEqualTo(10L);
    }

    private static FileData fileWithId(long id, String token, Instant expiresAt) {
        return FileData.builder().id(id).token(token).originalName(token + ".txt").sizeInBytes(10L)
                .storageKey("secret-" + token).sentDate(NOW.minusSeconds(3600)).expirationDate(expiresAt)
                .ownerId(7L).build();
    }

    @Test
    void summariesCarryTheirTagsSortedIgnoringCase() {
        ownerHas(fileWithId(1L, "a", NOW.plusSeconds(1)), fileWithId(2L, "b", NOW.plusSeconds(1)));
        given(this.tags.labelsByFile(any())).willReturn(Map.of(1L, List.of("alpha", "Beta")));

        List<FileSummary> result = this.service.list(KEYCLOAK_ID, null, null);

        assertThat(result).extracting(FileSummary::tags)
                .containsExactly(List.of("alpha", "Beta"), List.of());
        verify(this.tags, times(1)).labelsByFile(any());
    }

    @Test
    void theTagFilterIgnoresCase() {
        ownerHas(fileWithId(1L, "a", NOW.plusSeconds(1)), fileWithId(2L, "b", NOW.plusSeconds(1)));
        given(this.tags.labelsByFile(any())).willReturn(Map.of(1L, List.of("factures")));

        assertThat(this.service.list(KEYCLOAK_ID, null, "FACTURES")).extracting(FileSummary::token)
                .containsExactly("a");
    }

    @Test
    void theTagFilterCombinesWithStatus() {
        ownerHas(fileWithId(1L, "live", NOW.plusSeconds(1)), fileWithId(2L, "dead", NOW.minusSeconds(1)),
                fileWithId(3L, "deadOther", NOW.minusSeconds(1)));
        given(this.tags.labelsByFile(any())).willReturn(
                Map.of(1L, List.of("x"), 2L, List.of("x"), 3L, List.of("y")));

        assertThat(this.service.list(KEYCLOAK_ID, "expired", "x")).extracting(FileSummary::token)
                .containsExactly("dead");
    }

    @Test
    void anUnknownTagGivesAnEmptyList() {
        ownerHas(fileWithId(1L, "a", NOW.plusSeconds(1)));
        given(this.tags.labelsByFile(any())).willReturn(Map.of(1L, List.of("x")));

        assertThat(this.service.list(KEYCLOAK_ID, null, "nope")).isEmpty();
    }

    @Test
    void anEmptyTagMeansNoFilter() {
        ownerHas(fileWithId(1L, "a", NOW.plusSeconds(1)));

        assertThat(this.service.list(KEYCLOAK_ID, null, "")).hasSize(1);
    }

    @Test
    void tagsOfAnUnknownUserIsEmptyWithoutCreatingAnAccount() {
        given(this.users.findByKeycloakId(KEYCLOAK_ID)).willReturn(Optional.empty());

        assertThat(this.service.tags(KEYCLOAK_ID)).isEmpty();
        verify(this.users, never()).createIfAbsent(any());
        verifyNoInteractions(this.tags);
    }

    @Test
    void tagsListsTheLabelsOfTheUser() {
        given(this.users.findByKeycloakId(KEYCLOAK_ID))
                .willReturn(Optional.of(new UserAccount(7L, KEYCLOAK_ID, null, NOW)));
        given(this.tags.labelsOf(7L)).willReturn(List.of("a", "B"));

        assertThat(this.service.tags(KEYCLOAK_ID)).containsExactly("a", "B");
    }

    @Test
    void unknownUserGetsAnEmptyListWithoutCreatingAnAccount() {
        given(this.users.findByKeycloakId(KEYCLOAK_ID)).willReturn(Optional.empty());

        assertThat(this.service.list(KEYCLOAK_ID, null, null)).isEmpty();

        verify(this.users, never()).createIfAbsent(any());
    }

    @Test
    void anUnknownStatusIsRejected() {
        assertThatThrownBy(() -> this.service.list(KEYCLOAK_ID, "recent", null))
                .isInstanceOf(MyFilesExceptions.InvalidStatus.class);
    }

    private void callerIs7() {
        given(this.users.findByKeycloakId(KEYCLOAK_ID))
                .willReturn(Optional.of(new UserAccount(7L, KEYCLOAK_ID, null, NOW)));
    }

    /** Le dépôt supprime la ligne si elle appartient à l'utilisateur 7 et la renvoie. */
    private void callerOwns(FileData file) {
        callerIs7();
        given(this.files.deleteOwnedFile(file.getToken(), 7L)).willReturn(Optional.of(file));
    }

    @Test
    void deletingAFileTheCallerDoesNotOwnIsUnknown() {
        // Fichier d'un autre ou anonyme : la suppression conditionnée au propriétaire ne touche aucune ligne.
        callerIs7();
        given(this.files.deleteOwnedFile("foreign", 7L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> this.service.delete(KEYCLOAK_ID, "foreign"))
                .isInstanceOf(MyFilesExceptions.UnknownFile.class);

        verify(this.files).deleteOwnedFile("foreign", 7L);
        verifyNoInteractions(this.storage, this.pendingDeletions);
    }

    @Test
    void deletingAnUnknownTokenIsUnknown() {
        callerIs7();
        given(this.files.deleteOwnedFile("nope", 7L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> this.service.delete(KEYCLOAK_ID, "nope"))
                .isInstanceOf(MyFilesExceptions.UnknownFile.class);

        verify(this.files, never()).delete(any());
        verifyNoInteractions(this.storage, this.pendingDeletions);
    }

    @Test
    void deletingAsAnUnknownUserIsUnknown() {
        given(this.users.findByKeycloakId(KEYCLOAK_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> this.service.delete(KEYCLOAK_ID, "any"))
                .isInstanceOf(MyFilesExceptions.UnknownFile.class);

        verify(this.users, never()).createIfAbsent(any());
        verify(this.files, never()).deleteOwnedFile(any(), any());
        verifyNoInteractions(this.storage, this.pendingDeletions);
    }

    @Test
    void deletingRemovesTheRowInATransactionThenTheObjectThenItsPendingEntry() {
        FileData mine = file("mine", NOW.plusSeconds(1), null);
        callerOwns(mine);

        this.service.delete(KEYCLOAK_ID, "mine");

        InOrder order = inOrder(this.transactionManager, this.files, this.storage, this.pendingDeletions);
        order.verify(this.transactionManager).getTransaction(any());
        order.verify(this.files).deleteOwnedFile("mine", 7L);
        order.verify(this.transactionManager).commit(any());
        order.verify(this.storage).deleteFile("secret-mine");
        order.verify(this.pendingDeletions).remove("secret-mine");
    }

    @Test
    void aStorageFailureKeepsThePendingEntry() {
        FileData mine = file("mine", NOW.plusSeconds(1), null);
        callerOwns(mine);
        willThrow(SdkClientException.create("down")).given(this.storage).deleteFile("secret-mine");

        this.service.delete(KEYCLOAK_ID, "mine");

        verify(this.files).deleteOwnedFile("mine", 7L);
        verify(this.pendingDeletions, never()).remove(any());
    }

    @Test
    void aPendingEntryFailureIsNotRaised() {
        FileData mine = file("mine", NOW.plusSeconds(1), null);
        callerOwns(mine);
        willThrow(new IllegalStateException("db")).given(this.pendingDeletions).remove("secret-mine");

        this.service.delete(KEYCLOAK_ID, "mine");

        verify(this.storage).deleteFile("secret-mine");
    }

    @Test
    void anAlreadyPurgedFileSkipsStorage() {
        FileData purged = file("purged", NOW.minusSeconds(1), null);
        purged.setPurgeDataDate(NOW.minusSeconds(5));
        callerOwns(purged);

        this.service.delete(KEYCLOAK_ID, "purged");

        verify(this.files).deleteOwnedFile("purged", 7L);
        verifyNoInteractions(this.storage, this.pendingDeletions);
    }

    @Test
    void replacingTagsOnAFileTheCallerDoesNotOwnIsUnknown() {
        callerIs7();
        FileData foreign = fileOwnedBy("foreign", 8L);
        given(this.files.findByToken("foreign")).willReturn(Optional.of(foreign));

        assertThatThrownBy(() -> this.service.replaceTags(KEYCLOAK_ID, "foreign", List.of("x")))
                .isInstanceOf(MyFilesExceptions.UnknownFile.class);

        verifyNoInteractions(this.tags);
    }

    @Test
    void replacingTagsOnAnAnonymousFileIsUnknown() {
        callerIs7();
        FileData anonymous = fileOwnedBy("anon", null);
        given(this.files.findByToken("anon")).willReturn(Optional.of(anonymous));

        assertThatThrownBy(() -> this.service.replaceTags(KEYCLOAK_ID, "anon", List.of("x")))
                .isInstanceOf(MyFilesExceptions.UnknownFile.class);

        verifyNoInteractions(this.tags);
    }

    @Test
    void replacingTagsAsAnUnknownUserIsUnknown() {
        given(this.users.findByKeycloakId(KEYCLOAK_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> this.service.replaceTags(KEYCLOAK_ID, "any", List.of()))
                .isInstanceOf(MyFilesExceptions.UnknownFile.class);

        verifyNoInteractions(this.tags);
    }

    @Test
    void replacingTagsAppliesCleanedLabelsForTheOwnerAndReturnsTheFreshOnes() {
        callerIs7();
        FileData mine = file("mine", NOW.plusSeconds(1), null);
        given(this.files.findByToken("mine")).willReturn(Optional.of(mine));
        given(this.files.lockById(1L)).willReturn(Optional.of(1));
        given(this.tags.findOrCreate(7L, "a")).willReturn(11L);
        given(this.tags.labelsByFile(List.of(1L))).willReturn(Map.of(1L, List.of("a")));

        FileSummary result = this.service.replaceTags(KEYCLOAK_ID, "mine", List.of(" a ", "A"));

        verify(this.tags).replaceLinks(1L, List.of(11L));
        assertThat(result.tags()).containsExactly("a");
        assertThat(result.token()).isEqualTo("mine");
    }

    @Test
    void replacingTagsWithNullRemovesThemAll() {
        callerIs7();
        given(this.files.findByToken("mine")).willReturn(Optional.of(file("mine", NOW.plusSeconds(1), null)));
        given(this.files.lockById(1L)).willReturn(Optional.of(1));

        FileSummary result = this.service.replaceTags(KEYCLOAK_ID, "mine", null);

        verify(this.tags).replaceLinks(1L, List.of());
        assertThat(result.tags()).isEmpty();
    }

    @Test
    void replacingTagsRefusesInvalidLabelsAfterTheOwnershipCheck() {
        callerIs7();
        given(this.files.findByToken("mine")).willReturn(Optional.of(file("mine", NOW.plusSeconds(1), null)));

        assertThatThrownBy(() -> this.service.replaceTags(KEYCLOAK_ID, "mine", List.of("a,b")))
                .isInstanceOf(TagExceptions.Invalid.class);

        verify(this.tags, never()).replaceLinks(any(Long.class), any());
    }

    @Test
    void replacingTagsOnAFileDeletedMeanwhileIsUnknown() {
        callerIs7();
        given(this.files.findByToken("mine")).willReturn(Optional.of(file("mine", NOW.plusSeconds(1), null)));
        given(this.files.lockById(1L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> this.service.replaceTags(KEYCLOAK_ID, "mine", List.of("a")))
                .isInstanceOf(MyFilesExceptions.UnknownFile.class);

        verify(this.tags, never()).findOrCreate(any(Long.class), any());
        verify(this.tags, never()).replaceLinks(any(Long.class), any());
        verify(this.transactionManager).rollback(any());
    }

    @Test
    void theFileIsLockedBeforeItsTagsAreTouched() {
        callerIs7();
        given(this.files.findByToken("mine")).willReturn(Optional.of(file("mine", NOW.plusSeconds(1), null)));
        given(this.files.lockById(1L)).willReturn(Optional.of(1));
        given(this.tags.findOrCreate(7L, "a")).willReturn(11L);

        this.service.replaceTags(KEYCLOAK_ID, "mine", List.of("a"));

        InOrder order = inOrder(this.transactionManager, this.files, this.tags);
        order.verify(this.transactionManager).getTransaction(any());
        order.verify(this.files).lockById(1L);
        order.verify(this.tags).findOrCreate(7L, "a");
        order.verify(this.tags).replaceLinks(1L, List.of(11L));
    }

}
