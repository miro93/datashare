package io.github.miro93.datashare.repository;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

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

}
