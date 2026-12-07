package io.github.miro93.datashare.service;

import io.github.miro93.datashare.repository.TagRepository;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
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

    /** Erreur telle que Spring la traduit : l'exception JDBC d'origine, avec son SQLState, en cause. */
    private static DataIntegrityViolationException integrityViolation(String sqlState) {
        return new DataIntegrityViolationException("violation", new SQLException("violation", sqlState));
    }

    /** Clé étrangère manquante : le tag a été supprimé entre sa récupération et la pose du lien. */
    private static DataIntegrityViolationException deletedTag() {
        return integrityViolation("23503");
    }

    /** Interblocage détecté par PostgreSQL (40P01), tel que Spring le traduit. */
    private static CannotAcquireLockException deadlock() {
        return new CannotAcquireLockException("deadlock", new SQLException("deadlock detected", "40P01"));
    }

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
    void aForeignKeyViolationIsRetriedOnceInANewTransaction() {
        AtomicInteger attempts = new AtomicInteger();

        String result = this.service.inTransactionWithRetry(() -> {
            if (attempts.incrementAndGet() == 1) {
                throw deletedTag();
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
    void aDeadlockIsRetriedOnceInANewTransaction() {
        AtomicInteger attempts = new AtomicInteger();

        String result = this.service.inTransactionWithRetry(() -> {
            if (attempts.incrementAndGet() == 1) {
                throw deadlock();
            }
            return "fait";
        });

        assertThat(result).isEqualTo("fait");
        assertThat(attempts).hasValue(2);
        verify(this.transactionManager).rollback(any());
        verify(this.transactionManager).commit(any());
    }

    @Test
    void aSecondDeadlockIsNotRetried() {
        AtomicInteger attempts = new AtomicInteger();

        assertThatThrownBy(() -> this.service.inTransactionWithRetry(() -> {
            attempts.incrementAndGet();
            throw deadlock();
        })).isInstanceOf(CannotAcquireLockException.class);

        assertThat(attempts).hasValue(2);
    }

    @Test
    void aSecondForeignKeyViolationIsNotRetried() {
        AtomicInteger attempts = new AtomicInteger();

        assertThatThrownBy(() -> this.service.inTransactionWithRetry(() -> {
            attempts.incrementAndGet();
            throw deletedTag();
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

    @Test
    void anotherIntegrityViolationIsNotRetried() {
        AtomicInteger attempts = new AtomicInteger();

        // 23505 : violation d'unicité, rejouer ne changerait rien.
        assertThatThrownBy(() -> this.service.inTransactionWithRetry(() -> {
            attempts.incrementAndGet();
            throw integrityViolation("23505");
        })).isInstanceOf(DataIntegrityViolationException.class);

        assertThat(attempts).hasValue(1);
    }

    @Test
    void anIntegrityViolationWithoutSqlStateIsNotRetried() {
        AtomicInteger attempts = new AtomicInteger();

        assertThatThrownBy(() -> this.service.inTransactionWithRetry(() -> {
            attempts.incrementAndGet();
            throw new DataIntegrityViolationException("sans cause");
        })).isInstanceOf(DataIntegrityViolationException.class);

        assertThat(attempts).hasValue(1);
    }

    @Test
    void callingItInsideATransactionIsRefused() {
        AtomicInteger attempts = new AtomicInteger();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThatThrownBy(() -> this.service.inTransactionWithRetry(attempts::incrementAndGet))
                    .isInstanceOf(IllegalStateException.class);
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }

        assertThat(attempts).hasValue(0);
        verify(this.transactionManager, never()).getTransaction(any());
    }

}
