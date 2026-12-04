package io.github.miro93.datashare.repository;

import io.github.miro93.datashare.TestcontainersConfiguration;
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

    @Test
    void processedKeysAreRemovedAndFailedOnesKept() {
        enqueue("a", "b", "c");

        final int removed = repository.removeProcessed(key -> !key.equals("b"), 100);

        assertThat(removed).isEqualTo(2);
        assertThat(remainingKeys()).containsExactly("b");
    }

    @Test
    void batchSizeLimitsTheRowsHandled() {
        enqueue("a", "b", "c");
        final List<String> seen = new ArrayList<>();

        final int removed = repository.removeProcessed(key -> seen.add(key), 2);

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

            final int removed = repository.removeProcessed(key -> seen.add(key), 100);

            assertThat(seen).containsExactly("free");
            assertThat(removed).isEqualTo(1);
        } finally {
            release.countDown();
            holder.get(30, TimeUnit.SECONDS);
        }
        assertThat(remainingKeys()).containsExactly("locked");
    }

}
