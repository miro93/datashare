package io.github.miro93.datashare.service;

import io.github.miro93.datashare.repository.PendingDeletionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StorageCleanupJobUnitTests {

    @Mock
    private PendingDeletionRepository pendingDeletions;

    @Mock
    private StorageService storage;

    private StorageCleanupJob job(boolean enabled) {
        return new StorageCleanupJob(pendingDeletions, storage, enabled);
    }

    @SuppressWarnings("unchecked")
    private Predicate<String> capturedPredicate() {
        final ArgumentCaptor<Predicate<String>> captor = ArgumentCaptor.forClass(Predicate.class);
        verify(pendingDeletions).removeProcessed(captor.capture(), anyInt());
        return captor.getValue();
    }

    @Test
    void eachQueuedObjectIsDeleted() {
        when(pendingDeletions.removeProcessed(any(), anyInt())).thenReturn(0);

        job(true).run();

        final Predicate<String> deleteObject = capturedPredicate();
        assertThat(deleteObject.test("cle-1")).isTrue();
        verify(storage).deleteFile("cle-1");
    }

    @Test
    void aFailingObjectIsReportedAsNotDone() {
        when(pendingDeletions.removeProcessed(any(), anyInt())).thenReturn(0);
        doThrow(new RuntimeException("S3 indisponible")).when(storage).deleteFile("cle-2");

        job(true).run();

        assertThat(capturedPredicate().test("cle-2")).isFalse();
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
