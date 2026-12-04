package io.github.miro93.datashare.repository;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fichiers dont la date d'expiration est passée et dont le contenu n'a pas encore été purgé.
 */
@Repository
public class ExpiredFileRepository {

    private final JdbcClient jdbc;

    public ExpiredFileRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Purge un lot de fichiers expirés, du plus ancien au plus récent : un fichier anonyme est supprimé, celui
     * d'un utilisateur reste dans son historique avec {@code date_purge_contenu} renseignée. Dans les deux cas,
     * un trigger met la clé S3 en file (table objet_a_supprimer).
     * <p>
     * Les lignes sont verrouillées (SKIP LOCKED) jusqu'à la fin de la transaction : deux instances de l'API
     * ne traitent jamais le même fichier, la seconde passe aux suivants.
     *
     * @return le nombre de fichiers traités (supprimés ou marqués)
     */
    @Transactional
    public int purgeBatch(int batchSize) {
        return this.jdbc.sql("""
                        WITH lot AS (
                            SELECT id_fichier, id_utilisateur FROM fichier
                            WHERE date_purge_contenu IS NULL AND date_expiration <= now()
                            ORDER BY date_expiration, id_fichier
                            LIMIT :batchSize
                            FOR UPDATE SKIP LOCKED
                        ), supprimes AS (
                            DELETE FROM fichier f USING lot
                            WHERE f.id_fichier = lot.id_fichier AND lot.id_utilisateur IS NULL
                            RETURNING f.id_fichier
                        ), marques AS (
                            UPDATE fichier f SET date_purge_contenu = now() FROM lot
                            WHERE f.id_fichier = lot.id_fichier AND lot.id_utilisateur IS NOT NULL
                            RETURNING f.id_fichier
                        )
                        SELECT (SELECT count(*) FROM supprimes) + (SELECT count(*) FROM marques)
                        """)
                .param("batchSize", batchSize)
                .query(Integer.class)
                .single();
    }

}
