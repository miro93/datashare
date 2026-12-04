package io.github.miro93.datashare.repository;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.function.Predicate;

/**
 * Clés S3 mises de côté par le trigger de suppression d'un fichier (table objet_a_supprimer).
 */
@Repository
public class PendingDeletionRepository {

    private final JdbcClient jdbc;

    public PendingDeletionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Retire la clé de la file une fois l'objet supprimé du stockage.
     */
    public void remove(String storageKey) {
        this.jdbc.sql("DELETE FROM objet_a_supprimer WHERE cle_stockage = ?").param(storageKey).update();
    }

    /**
     * Traite un lot de la file, du plus ancien au plus récent : applique {@code deleteObject} à chaque clé
     * et retire de la file celles pour lesquelles il renvoie {@code true}. Les autres restent pour un
     * prochain passage.
     * <p>
     * Les lignes sont verrouillées (SKIP LOCKED) jusqu'à la fin de la transaction : deux instances de l'API
     * ne traitent jamais la même clé, la seconde passe aux lignes suivantes.
     *
     * @return le nombre de lignes retirées de la file
     */
    @Transactional
    public int removeProcessed(Predicate<String> deleteObject, int batchSize) {
        record QueuedObject(long id, String storageKey) {
        }

        final List<QueuedObject> batch = this.jdbc.sql("""
                        SELECT id_objet, cle_stockage FROM objet_a_supprimer
                        ORDER BY date_demande, id_objet
                        LIMIT :batchSize
                        FOR UPDATE SKIP LOCKED
                        """)
                .param("batchSize", batchSize)
                .query((rs, rowNum) -> new QueuedObject(rs.getLong("id_objet"), rs.getString("cle_stockage")))
                .list();

        int removed = 0;
        for (QueuedObject queued : batch) {
            if (deleteObject.test(queued.storageKey())) {
                removed += this.jdbc.sql("DELETE FROM objet_a_supprimer WHERE id_objet = ?")
                        .param(queued.id())
                        .update();
            }
        }
        return removed;
    }

}
