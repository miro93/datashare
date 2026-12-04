package io.github.miro93.datashare.service;

import io.github.miro93.datashare.repository.TagRepository;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class TagServiceUnitTests {

    private final TagRepository tags = mock(TagRepository.class);

    private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);

    private final TagService service = new TagService(this.tags, new TransactionTemplate(this.transactionManager));

    @Test
    void applyTagsLinksTheOwnersTagsToTheFile() {
        given(this.tags.findOrCreate(42L, "factures")).willReturn(1L);
        given(this.tags.findOrCreate(42L, "Perso")).willReturn(2L);

        this.service.applyTags(42L, 7L, List.of("factures", "Perso"));

        verify(this.tags).replaceLinks(7L, List.of(1L, 2L));
    }

    @Test
    void applyTagsWithAnEmptyListRemovesTheLinks() {
        this.service.applyTags(42L, 7L, List.of());

        verify(this.tags, never()).findOrCreate(any(Long.class), any());
        verify(this.tags).replaceLinks(7L, List.of());
    }

    @Test
    void theWorkRunsInATransaction() {
        String result = this.service.inTransactionWithRetry(() -> "fait");

        assertThat(result).isEqualTo("fait");
        verify(this.transactionManager).getTransaction(any());
        verify(this.transactionManager).commit(any());
    }

    @Test
    void anIntegrityViolationIsRetriedOnceInANewTransaction() {
        AtomicInteger attempts = new AtomicInteger();

        String result = this.service.inTransactionWithRetry(() -> {
            if (attempts.incrementAndGet() == 1) {
                throw new DataIntegrityViolationException("tag supprimé entre-temps");
            }
            return "fait";
        });

        assertThat(result).isEqualTo("fait");
        assertThat(attempts).hasValue(2);
        // La première transaction est annulée, la seconde est neuve et validée.
        verify(this.transactionManager, times(2)).getTransaction(any());
        verify(this.transactionManager).rollback(any());
        verify(this.transactionManager).commit(any());
    }

    @Test
    void aSecondIntegrityViolationIsNotRetried() {
        AtomicInteger attempts = new AtomicInteger();

        assertThatThrownBy(() -> this.service.inTransactionWithRetry(() -> {
            attempts.incrementAndGet();
            throw new DataIntegrityViolationException("tag supprimé entre-temps");
        })).isInstanceOf(DataIntegrityViolationException.class);

        assertThat(attempts).hasValue(2);
        verify(this.transactionManager, times(2)).rollback(any());
        verify(this.transactionManager, never()).commit(any());
    }

    @Test
    void otherFailuresAreNotRetried() {
        AtomicInteger attempts = new AtomicInteger();

        assertThatThrownBy(() -> this.service.inTransactionWithRetry(() -> {
            attempts.incrementAndGet();
            throw new IllegalStateException("base indisponible");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(attempts).hasValue(1);
    }

}
