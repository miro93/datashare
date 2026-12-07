package io.github.miro93.datashare.repository;

import io.github.miro93.datashare.TestcontainersConfiguration;
import io.github.miro93.datashare.repository.PendingDeletionRepository.Outcome;
import io.github.miro93.datashare.repository.PendingDeletionRepository.PendingDeletion;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * File des objets S3 à supprimer, face à un vrai PostgreSQL.
 */
@Tag("integration")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class PendingDeletionRepositoryTests {

    @Autowired
    private PendingDeletionRepository repository;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    @AfterEach
    void emptyQueue() {
        jdbc.sql("DELETE FROM objet_a_supprimer").update();
    }

    private void enqueue(String... keys) {
        for (String key : keys) {
            jdbc.sql("INSERT INTO objet_a_supprimer (cle_stockage) VALUES (?)").param(key).update();
        }
    }

    private List<String> remainingKeys() {
        return jdbc.sql("SELECT cle_stockage FROM objet_a_supprimer ORDER BY id_objet").query(String.class).list();
    }

    /** Supprime toutes les clés, sauf celles indiquées, en échec. */
    private static Function<PendingDeletion, Outcome> failing(String... failed) {
        return queued -> List.of(failed).contains(queued.storageKey()) ? Outcome.FAILED : Outcome.DELETED;
    }

    private Function<PendingDeletion, Outcome> recording(List<String> seen) {
        return queued -> {
            seen.add(queued.storageKey());
            return Outcome.DELETED;
        };
    }

    private int attempts(String key) {
        return jdbc.sql("SELECT tentatives FROM objet_a_supprimer WHERE cle_stockage = ?").param(key)
                .query(Integer.class).single();
    }

    /** Délai avant le prochain essai, en secondes, mesuré par PostgreSQL. */
    private long secondsUntilRetry(String key) {
        return jdbc.sql("SELECT extract(epoch FROM prochain_essai - now())::bigint FROM objet_a_supprimer "
                        + "WHERE cle_stockage = ?").param(key).query(Long.class).single();
    }

    @Test
    void processedKeysAreRemovedAndFailedOnesKept() {
        enqueue("a", "b", "c");

        final int removed = repository.removeProcessed(failing("b"), 100);

        assertThat(removed).isEqualTo(2);
        assertThat(remainingKeys()).containsExactly("b");
    }

    @Test
    void aFailedKeyIsRetriedLaterWithAGrowingDelay() {
        enqueue("b");

        repository.removeProcessed(failing("b"), 100);
        assertThat(attempts("b")).isEqualTo(1);
        assertThat(secondsUntilRetry("b")).isBetween(50L, 60L);

        // Pas encore l'heure : la clé n'est pas reprise.
        final List<String> seen = new ArrayList<>();
        repository.removeProcessed(recording(seen), 100);
        assertThat(seen).isEmpty();

        jdbc.sql("UPDATE objet_a_supprimer SET prochain_essai = now()").update();
        repository.removeProcessed(failing("b"), 100);
        assertThat(attempts("b")).isEqualTo(2);
        assertThat(secondsUntilRetry("b")).isBetween(110L, 120L);
    }

    @Test
    void theRetryDelayIsCappedAtOneDay() {
        enqueue("b");
        // Bien au-delà du plafond : le calcul ne doit pas déborder le type interval.
        jdbc.sql("UPDATE objet_a_supprimer SET tentatives = 5000").update();

        repository.removeProcessed(failing("b"), 100);

        assertThat(secondsUntilRetry("b")).isBetween(86_390L, 86_400L);
    }

    @Test
    void failingKeysNoLongerBlockTheQueue() {
        // Issue #26 : un lot entier de clés en échec ne doit pas empêcher de traiter les suivantes.
        enqueue("bad-1", "bad-2", "good");

        repository.removeProcessed(failing("bad-1", "bad-2"), 2);
        final int removed = repository.removeProcessed(failing("bad-1", "bad-2"), 2);

        assertThat(removed).isEqualTo(1);
        assertThat(remainingKeys()).containsExactly("bad-1", "bad-2");
    }

    @Test
    void aKeyNotTriedIsLeftUnchanged() {
        enqueue("a");

        final int removed = repository.removeProcessed(queued -> Outcome.NOT_TRIED, 100);

        assertThat(removed).isZero();
        assertThat(attempts("a")).isZero();
        assertThat(secondsUntilRetry("a")).isLessThanOrEqualTo(0L);
    }

    @Test
    void theKeyCarriesItsPreviousAttempts() {
        enqueue("a");
        jdbc.sql("UPDATE objet_a_supprimer SET tentatives = 4").update();
        final List<Integer> attempts = new ArrayList<>();

        repository.removeProcessed(queued -> {
            attempts.add(queued.attempts());
            return Outcome.DELETED;
        }, 100);

        assertThat(attempts).containsExactly(4);
    }

    @Test
    void batchSizeLimitsTheRowsHandled() {
        enqueue("a", "b", "c");
        final List<String> seen = new ArrayList<>();

        final int removed = repository.removeProcessed(recording(seen), 2);

        assertThat(removed).isEqualTo(2);
        assertThat(seen).containsExactly("a", "b");
        assertThat(remainingKeys()).containsExactly("c");
    }

    @Test
    void rowsLockedByAnotherTransactionAreSkipped() throws Exception {
        enqueue("locked", "free");
        final CountDownLatch lockHeld = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);

        // Seconde transaction : verrouille la ligne « locked » et la garde jusqu'à la fin du test.
        final CompletableFuture<Void> holder = CompletableFuture.runAsync(() ->
                new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                    jdbc.sql("SELECT id_objet FROM objet_a_supprimer WHERE cle_stockage = 'locked' FOR UPDATE")
                            .query().listOfRows();
                    lockHeld.countDown();
                    try {
                        release.await(30, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }));
        try {
            assertThat(lockHeld.await(30, TimeUnit.SECONDS)).isTrue();
            final List<String> seen = new ArrayList<>();

            final int removed = repository.removeProcessed(recording(seen), 100);

            assertThat(seen).containsExactly("free");
            assertThat(removed).isEqualTo(1);
        } finally {
            release.countDown();
            holder.get(30, TimeUnit.SECONDS);
        }
        assertThat(remainingKeys()).containsExactly("locked");
    }

}
