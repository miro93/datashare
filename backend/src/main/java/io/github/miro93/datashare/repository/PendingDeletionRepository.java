package io.github.miro93.datashare.repository;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.function.Function;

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

    /** Clé en file et nombre d'essais déjà faits. */
    public record PendingDeletion(String storageKey, int attempts) {
    }

    /** Résultat du traitement d'une clé. */
    public enum Outcome {
        /** Objet supprimé du stockage : la clé quitte la file. */
        DELETED,
        /** Échec : la clé reste en file et son prochain essai est reporté. */
        FAILED,
        /** Clé non tentée (stockage jugé indisponible) : la clé reste en file, inchangée. */
        NOT_TRIED
    }

    /**
     * Traite un lot de clés dont l'heure du prochain essai est passée, de la plus en retard à la plus
     * récente : applique {@code deleteObject} à chaque clé, retire de la file celles supprimées et
     * reporte les autres. Après un échec, la clé attend 1 min × 2^(essais déjà faits), au plus 1 jour :
     * une clé en échec permanent laisse passer les suivantes.
     * <p>
     * Les lignes sont verrouillées (SKIP LOCKED) jusqu'à la fin de la transaction : deux instances de l'API
     * ne traitent jamais la même clé, la seconde passe aux lignes suivantes.
     *
     * @return le nombre de lignes retirées de la file
     */
    @Transactional
    public int removeProcessed(Function<PendingDeletion, Outcome> deleteObject, int batchSize) {
        record QueuedObject(long id, PendingDeletion pending) {
        }

        final List<QueuedObject> batch = this.jdbc.sql("""
                        SELECT id_objet, cle_stockage, tentatives FROM objet_a_supprimer
                        WHERE prochain_essai <= now()
                        ORDER BY prochain_essai, id_objet
                        LIMIT :batchSize
                        FOR UPDATE SKIP LOCKED
                        """)
                .param("batchSize", batchSize)
                .query((rs, rowNum) -> new QueuedObject(rs.getLong("id_objet"),
                        new PendingDeletion(rs.getString("cle_stockage"), rs.getInt("tentatives"))))
                .list();

        int removed = 0;
        for (QueuedObject queued : batch) {
            switch (deleteObject.apply(queued.pending())) {
                case DELETED -> removed += this.jdbc.sql("DELETE FROM objet_a_supprimer WHERE id_objet = ?")
                        .param(queued.id())
                        .update();
                case FAILED -> this.jdbc.sql("""
                                UPDATE objet_a_supprimer
                                SET tentatives = tentatives + 1,
                                    prochain_essai = now() + least(interval '1 minute' * power(2, least(tentatives, 11)),
                                                                   interval '1 day')
                                WHERE id_objet = ?
                                """)
                        .param(queued.id())
                        .update();
                case NOT_TRIED -> {
                    // Laissée telle quelle pour le prochain passage.
                }
            }
        }
        return removed;
    }

}
