package io.github.miro93.datashare.service;

import io.github.miro93.datashare.repository.PendingDeletionRepository;
import io.github.miro93.datashare.repository.PendingDeletionRepository.Outcome;
import io.github.miro93.datashare.repository.PendingDeletionRepository.PendingDeletion;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.util.function.Function;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class StorageCleanupJobUnitTests {

    @Mock
    private PendingDeletionRepository pendingDeletions;

    @Mock
    private StorageService storage;

    private StorageCleanupJob job(boolean enabled) {
        return new StorageCleanupJob(pendingDeletions, storage, enabled);
    }

    /** Lance un passage et renvoie la fonction que la tâche applique à chaque clé. */
    @SuppressWarnings("unchecked")
    private Function<PendingDeletion, Outcome> deleteFunctionOf(StorageCleanupJob job) {
        when(pendingDeletions.removeProcessed(any(), anyInt())).thenReturn(0);
        job.run();
        final ArgumentCaptor<Function<PendingDeletion, Outcome>> captor = ArgumentCaptor.forClass(Function.class);
        verify(pendingDeletions).removeProcessed(captor.capture(), anyInt());
        return captor.getValue();
    }

    private static PendingDeletion key(String name) {
        return new PendingDeletion(name, 0);
    }

    @Test
    void eachQueuedObjectIsDeleted() {
        assertThat(deleteFunctionOf(job(true)).apply(key("cle-1"))).isEqualTo(Outcome.DELETED);
        verify(storage).deleteFile("cle-1");
    }

    @Test
    void aFailingObjectIsReportedAsFailed() {
        doThrow(new RuntimeException("S3 indisponible")).when(storage).deleteFile("cle-2");

        assertThat(deleteFunctionOf(job(true)).apply(key("cle-2"))).isEqualTo(Outcome.FAILED);
    }

    @Test
    void afterFiveFailuresInARowTheStorageIsLeftAlone(CapturedOutput output) {
        // S3 en panne : le circuit s'ouvre, les clés suivantes ne sont ni tentées ni pénalisées.
        doThrow(new RuntimeException("S3 indisponible")).when(storage).deleteFile(anyString());
        final StorageCleanupJob job = job(true);
        final Function<PendingDeletion, Outcome> delete = deleteFunctionOf(job);

        final var outcomes = IntStream.range(0, 7).mapToObj(i -> delete.apply(key("cle-" + i))).toList();

        assertThat(outcomes).containsExactly(Outcome.FAILED, Outcome.FAILED, Outcome.FAILED, Outcome.FAILED,
                Outcome.FAILED, Outcome.NOT_TRIED, Outcome.NOT_TRIED);
        verify(storage, times(5)).deleteFile(anyString());
        assertThat(job.circuitBreaker().getState()).isEqualTo(CircuitBreaker.State.OPEN);
        assertThat(output).contains("Stockage indisponible");
    }

    @Test
    void aSuccessfulTrialCallClosesTheCircuit() {
        final StorageCleanupJob job = job(true);
        final Function<PendingDeletion, Outcome> delete = deleteFunctionOf(job);
        job.circuitBreaker().transitionToOpenState();
        job.circuitBreaker().transitionToHalfOpenState();

        assertThat(delete.apply(key("cle-1"))).isEqualTo(Outcome.DELETED);

        assertThat(job.circuitBreaker().getState()).isEqualTo(CircuitBreaker.State.CLOSED);
    }

    @Test
    void anOpenCircuitStopsThePass() {
        final StorageCleanupJob job = job(true);
        job.circuitBreaker().transitionToOpenState();
        // Le lot annonce 100 lignes traitées : sans l'arrêt sur circuit ouvert, la tâche lirait le suivant.
        when(pendingDeletions.removeProcessed(any(), anyInt())).thenAnswer(invocation -> {
            final Function<PendingDeletion, Outcome> delete = invocation.getArgument(0);
            assertThat(delete.apply(key("cle-1"))).isEqualTo(Outcome.NOT_TRIED);
            return StorageCleanupJob.BATCH_SIZE;
        });

        job.run();

        // Le lot est lu, mais aucune clé n'est tentée et on ne passe pas au lot suivant.
        verify(pendingDeletions, times(1)).removeProcessed(any(), anyInt());
        verify(storage, never()).deleteFile(anyString());
    }

    @Test
    void aKeyFailingForTheTenthTimeIsReported(CapturedOutput output) {
        doThrow(new RuntimeException("S3 indisponible")).when(storage).deleteFile("tenace");

        deleteFunctionOf(job(true)).apply(new PendingDeletion("tenace", 9));

        assertThat(output).contains("10 essais").doesNotContain("tenace");
    }

    @Test
    void itKeepsGoingWhileBatchesAreFull() {
        when(pendingDeletions.removeProcessed(any(), anyInt())).thenReturn(StorageCleanupJob.BATCH_SIZE, 3);

        job(true).run();

        verify(pendingDeletions, times(2)).removeProcessed(any(), anyInt());
    }

    @Test
    void aDisabledJobDoesNothing() {
        job(false).run();

        verifyNoInteractions(pendingDeletions, storage);
    }

    @Test
    void drainQueueIgnoresTheCleanupSwitch() {
        when(pendingDeletions.removeProcessed(any(), anyInt())).thenReturn(4);

        assertThat(job(false).drainQueue()).isEqualTo(4);

        verify(pendingDeletions).removeProcessed(any(), anyInt());
    }

}
