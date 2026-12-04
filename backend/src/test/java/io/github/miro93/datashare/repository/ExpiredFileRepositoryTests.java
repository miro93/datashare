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

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Purge des fichiers expirés, face à un vrai PostgreSQL.
 */
@Tag("integration")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class ExpiredFileRepositoryTests {

    @Autowired
    private ExpiredFileRepository repository;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    @AfterEach
    void clean() {
        // Les tags partent avec leur utilisateur (CASCADE), les liens avec leur fichier.
        jdbc.sql("DELETE FROM utilisateur").update();
        jdbc.sql("DELETE FROM fichier").update();
        jdbc.sql("DELETE FROM objet_a_supprimer").update();
    }

    private long createUser() {
        return jdbc.sql("INSERT INTO utilisateur (id_keycloak) VALUES (?) RETURNING id_utilisateur")
                .param(UUID.randomUUID()).query(Long.class).single();
    }

    /** Insère un fichier expirant dans {@code expiresInSeconds} secondes (négatif : déjà expiré). */
    private long createFile(String storageKey, Long ownerId, int expiresInSeconds) {
        return jdbc.sql("INSERT INTO fichier (jeton, nom_original, type_mime, taille_octets, cle_stockage, "
                        + "id_utilisateur, date_expiration) VALUES (?, 'a.txt', 'text/plain', 5, ?, ?, "
                        + "now() + make_interval(secs => ?)) RETURNING id_fichier")
                .param(UUID.randomUUID().toString()).param(storageKey).param(ownerId).param(expiresInSeconds)
                .query(Long.class).single();
    }

    private List<String> queuedKeys() {
        return jdbc.sql("SELECT cle_stockage FROM objet_a_supprimer ORDER BY cle_stockage")
                .query(String.class).list();
    }

    private int fileRows(long fileId) {
        return jdbc.sql("SELECT count(*) FROM fichier WHERE id_fichier = ?").param(fileId)
                .query(Integer.class).single();
    }

    private boolean isPurged(long fileId) {
        return jdbc.sql("SELECT date_purge_contenu IS NOT NULL FROM fichier WHERE id_fichier = ?")
                .param(fileId).query(Boolean.class).single();
    }

    @Test
    void anExpiredAnonymousFileIsDeletedAndItsKeyQueued() {
        final long file = createFile("anon", null, -60);

        assertThat(repository.purgeBatch(100)).isEqualTo(1);

        assertThat(fileRows(file)).isZero();
        assertThat(queuedKeys()).containsExactly("anon");
    }

    @Test
    void anExpiredOwnedFileIsMarkedAndItsKeyQueued() {
        final long owner = createUser();
        final long file = createFile("owned", owner, -60);
        final long tag = jdbc.sql("INSERT INTO tag (id_utilisateur, libelle) VALUES (?, 'x') RETURNING id_tag")
                .param(owner).query(Long.class).single();
        jdbc.sql("INSERT INTO fichier_tag (id_fichier, id_tag) VALUES (?, ?)").param(file).param(tag).update();

        assertThat(repository.purgeBatch(100)).isEqualTo(1);

        assertThat(fileRows(file)).isEqualTo(1);
        assertThat(isPurged(file)).isTrue();
        assertThat(queuedKeys()).containsExactly("owned");
        assertThat(jdbc.sql("SELECT count(*) FROM fichier_tag WHERE id_fichier = ?").param(file)
                .query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void aFileNotYetExpiredIsUntouched() {
        final long file = createFile("fresh", createUser(), 60);

        assertThat(repository.purgeBatch(100)).isZero();

        assertThat(fileRows(file)).isEqualTo(1);
        assertThat(isPurged(file)).isFalse();
        assertThat(queuedKeys()).isEmpty();
    }

    @Test
    void aSecondPassPurgesNothing() {
        createFile("anon", null, -60);
        createFile("owned", createUser(), -60);

        assertThat(repository.purgeBatch(100)).isEqualTo(2);
        assertThat(repository.purgeBatch(100)).isZero();

        assertThat(queuedKeys()).containsExactly("anon", "owned");
    }

    @Test
    void deletingAPurgedFileQueuesNothing() {
        createFile("owned", createUser(), -60);
        repository.purgeBatch(100);
        jdbc.sql("DELETE FROM objet_a_supprimer").update();

        jdbc.sql("DELETE FROM fichier").update();

        assertThat(queuedKeys()).isEmpty();
    }

    @Test
    void batchSizeLimitsTheFilesHandled() {
        createFile("a", null, -30);
        createFile("b", null, -20);
        final long latest = createFile("c", null, -10);

        assertThat(repository.purgeBatch(2)).isEqualTo(2);
        // Les plus anciens d'abord : le fichier expiré le plus récemment est encore là.
        assertThat(fileRows(latest)).isEqualTo(1);
        assertThat(queuedKeys()).containsExactly("a", "b");
        assertThat(repository.purgeBatch(2)).isEqualTo(1);
        assertThat(queuedKeys()).containsExactly("a", "b", "c");
    }

    @Test
    void rowsLockedByAnotherTransactionAreSkipped() throws Exception {
        final long locked = createFile("locked", null, -60);
        createFile("free", null, -50);
        final CountDownLatch lockHeld = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);

        // Seconde transaction : verrouille le fichier « locked » et le garde jusqu'à la fin du test.
        final CompletableFuture<Void> holder = CompletableFuture.runAsync(() ->
                new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                    jdbc.sql("SELECT id_fichier FROM fichier WHERE id_fichier = ? FOR UPDATE").param(locked)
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

            assertThat(repository.purgeBatch(100)).isEqualTo(1);
        } finally {
            release.countDown();
            holder.get(30, TimeUnit.SECONDS);
        }
        assertThat(queuedKeys()).containsExactly("free");
        assertThat(fileRows(locked)).isEqualTo(1);
    }

}
