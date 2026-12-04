package io.github.miro93.datashare.service;

import io.github.miro93.datashare.repository.PendingDeletionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StorageCleanupJobUnitTests {

    @Mock
    private PendingDeletionRepository pendingDeletions;

    @Mock
    private StorageService storage;

    @InjectMocks
    private StorageCleanupJob job;

    @SuppressWarnings("unchecked")
    private Predicate<String> capturedPredicate() {
        final org.mockito.ArgumentCaptor<Predicate<String>> captor = org.mockito.ArgumentCaptor.forClass(Predicate.class);
        verify(pendingDeletions).removeProcessed(captor.capture(), anyInt());
        return captor.getValue();
    }

    @Test
    void eachQueuedObjectIsDeleted() {
        when(pendingDeletions.removeProcessed(any(), anyInt())).thenReturn(0);

        job.run();

        final Predicate<String> deleteObject = capturedPredicate();
        assertThat(deleteObject.test("cle-1")).isTrue();
        verify(storage).deleteFile("cle-1");
    }

    @Test
    void aFailingObjectIsReportedAsNotDone() {
        when(pendingDeletions.removeProcessed(any(), anyInt())).thenReturn(0);
        doThrow(new RuntimeException("S3 indisponible")).when(storage).deleteFile("cle-2");

        job.run();

        assertThat(capturedPredicate().test("cle-2")).isFalse();
    }

    @Test
    void itKeepsGoingWhileBatchesAreFull() {
        when(pendingDeletions.removeProcessed(any(), anyInt())).thenReturn(StorageCleanupJob.BATCH_SIZE, 3);

        job.run();

        verify(pendingDeletions, times(2)).removeProcessed(any(), anyInt());
    }

}
