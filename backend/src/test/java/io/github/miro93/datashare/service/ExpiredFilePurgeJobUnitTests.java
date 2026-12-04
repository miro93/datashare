package io.github.miro93.datashare.service;

import io.github.miro93.datashare.repository.ExpiredFileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ExpiredFilePurgeJobUnitTests {

    @Mock
    private ExpiredFileRepository expiredFiles;

    @Mock
    private StorageCleanupJob cleanup;

    private ExpiredFilePurgeJob job(boolean enabled) {
        return new ExpiredFilePurgeJob(expiredFiles, cleanup, enabled);
    }

    @Test
    void doesNothingWhenDisabled() {
        job(false).run();

        verifyNoInteractions(expiredFiles, cleanup);
    }

    @Test
    void purgesEveryBatchUntilFewerThanTheBatchSize() {
        when(expiredFiles.purgeBatch(ExpiredFilePurgeJob.BATCH_SIZE)).thenReturn(100, 100, 3);

        job(true).run();

        final InOrder order = inOrder(expiredFiles, cleanup);
        order.verify(expiredFiles, times(3)).purgeBatch(ExpiredFilePurgeJob.BATCH_SIZE);
        order.verify(cleanup).drainQueue();
    }

    @Test
    void drainsTheQueueEvenWhenNothingExpired() {
        when(expiredFiles.purgeBatch(ExpiredFilePurgeJob.BATCH_SIZE)).thenReturn(0);

        job(true).run();

        verify(cleanup).drainQueue();
    }

    @Test
    void drainsTheQueueEvenWhenAPurgeBatchFails() {
        when(expiredFiles.purgeBatch(ExpiredFilePurgeJob.BATCH_SIZE))
                .thenReturn(100).thenThrow(new RuntimeException("boom"));

        assertThatThrownBy(() -> job(true).run()).isInstanceOf(RuntimeException.class).hasMessage("boom");

        verify(cleanup).drainQueue();
    }

}
