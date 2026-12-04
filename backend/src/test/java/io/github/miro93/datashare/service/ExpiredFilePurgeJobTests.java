package io.github.miro93.datashare.service;

import io.github.miro93.datashare.TestcontainersConfiguration;
import io.github.miro93.datashare.dto.FileSummary;
import io.github.miro93.datashare.repository.ExpiredFileRepository;
import io.github.miro93.datashare.repository.TagRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

/**
 * Purge quotidienne de bout en bout : PostgreSQL réel, stockage S3 simulé.
 */
@Tag("integration")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class ExpiredFilePurgeJobTests {

    @Autowired
    private ExpiredFileRepository expiredFiles;

    @Autowired
    private StorageCleanupJob cleanupJob;

    @Autowired
    private MyFilesService myFiles;

    @Autowired
    private TagRepository tagRepository;

    @Autowired
    private JdbcClient jdbc;

    @MockitoBean
    private StorageService storage;

    @BeforeEach
    @AfterEach
    void clean() {
        jdbc.sql("DELETE FROM utilisateur").update();
        jdbc.sql("DELETE FROM fichier").update();
        jdbc.sql("DELETE FROM objet_a_supprimer").update();
    }

    private ExpiredFilePurgeJob job() {
        // purge-enabled vaut false en test : on construit le job à la main avec les beans réels.
        return new ExpiredFilePurgeJob(expiredFiles, cleanupJob, true);
    }

    private long createUser(UUID keycloakId) {
        return jdbc.sql("INSERT INTO utilisateur (id_keycloak) VALUES (?) RETURNING id_utilisateur")
                .param(keycloakId).query(Long.class).single();
    }

    private long createExpiredFile(String token, String storageKey, Long ownerId) {
        return jdbc.sql("INSERT INTO fichier (jeton, nom_original, type_mime, taille_octets, cle_stockage, "
                        + "id_utilisateur, date_expiration) VALUES (?, 'a.txt', 'text/plain', 5, ?, ?, "
                        + "now() - interval '1 minute') RETURNING id_fichier")
                .param(token).param(storageKey).param(ownerId).query(Long.class).single();
    }

    private int count(String sql, Object param) {
        return jdbc.sql(sql).param(param).query(Integer.class).single();
    }

    @Test
    void purgeRemovesExpiredContentEndToEnd() {
        final UUID keycloakId = UUID.randomUUID();
        final long owner = createUser(keycloakId);
        createExpiredFile("anon-token", "anon-key", null);
        final long owned = createExpiredFile("owned-token", "owned-key", owner);
        tagRepository.replaceLinks(owned, List.of(tagRepository.findOrCreate(owner, "Rapport")));

        job().run();

        verify(storage).deleteFile("anon-key");
        verify(storage).deleteFile("owned-key");
        assertThat(jdbc.sql("SELECT count(*) FROM objet_a_supprimer").query(Integer.class).single()).isZero();
        assertThat(count("SELECT count(*) FROM fichier WHERE jeton = ?", "anon-token")).isZero();
        assertThat(count("SELECT count(*) FROM fichier WHERE id_fichier = ? AND date_purge_contenu IS NOT NULL",
                owned)).isEqualTo(1);
        final List<FileSummary> expired = myFiles.list(keycloakId, "expired", null);
        assertThat(expired).hasSize(1);
        assertThat(expired.getFirst().token()).isEqualTo("owned-token");
        assertThat(expired.getFirst().tags()).containsExactly("Rapport");
    }

    @Test
    void aStorageFailureKeepsTheKeyQueued() {
        final long owned = createExpiredFile("owned-token", "owned-key", createUser(UUID.randomUUID()));
        doThrow(new RuntimeException("S3 indisponible")).when(storage).deleteFile("owned-key");

        job().run();

        assertThat(count("SELECT count(*) FROM objet_a_supprimer WHERE cle_stockage = ?", "owned-key"))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM fichier WHERE id_fichier = ? AND date_purge_contenu IS NOT NULL",
                owned)).isEqualTo(1);
    }

}
