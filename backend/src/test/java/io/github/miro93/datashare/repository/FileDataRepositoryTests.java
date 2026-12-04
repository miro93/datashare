package io.github.miro93.datashare.repository;

import io.github.miro93.datashare.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Requêtes écrites à la main du dépôt des fichiers, face à un vrai PostgreSQL.
 */
@Tag("integration")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class FileDataRepositoryTests {

    @Autowired
    private FileDataRepository repository;

    @Autowired
    private JdbcClient jdbc;

    @AfterEach
    void clean() {
        jdbc.sql("DELETE FROM fichier").update();
        jdbc.sql("DELETE FROM objet_a_supprimer").update();
    }

    private long createFile() {
        return jdbc.sql("INSERT INTO fichier (jeton, nom_original, type_mime, taille_octets, cle_stockage) "
                        + "VALUES (?, 'a.txt', 'text/plain', 5, ?) RETURNING id_fichier")
                .param(UUID.randomUUID().toString()).param(UUID.randomUUID().toString())
                .query(Long.class).single();
    }

    @Test
    void lockingAnExistingFileFindsIt() {
        assertThat(repository.lockById(createFile())).contains(1);
    }

    @Test
    void lockingADeletedFileFindsNothing() {
        final long file = createFile();
        jdbc.sql("DELETE FROM fichier WHERE id_fichier = ?").param(file).update();

        assertThat(repository.lockById(file)).isEmpty();
    }

}
