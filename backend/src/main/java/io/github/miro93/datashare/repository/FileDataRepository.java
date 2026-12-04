package io.github.miro93.datashare.repository;

import io.github.miro93.datashare.entity.FileData;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;

import java.util.List;
import java.util.Optional;

public interface FileDataRepository extends CrudRepository<FileData, Long> {

    /**
     * @param token jeton public du fichier (colonne jeton, unique)
     */
    Optional<FileData> findByToken(String token);

    /**
     * @param ownerId clé interne de l'utilisateur propriétaire (colonne id_utilisateur)
     * @return ses fichiers du plus récent au plus ancien (index idx_fichier_utilisateur) ; à date
     * d'envoi égale, le dernier créé d'abord, pour un ordre stable
     */
    List<FileData> findByOwnerIdOrderBySentDateDescIdDesc(Long ownerId);

    /**
     * Supprime le fichier seulement s'il appartient à {@code ownerId}, en une seule instruction :
     * la vérification du propriétaire et la suppression ne peuvent pas être séparées.
     *
     * @return la clé de stockage et la date de purge de la ligne supprimée ; vide si aucune ligne
     * ne correspond (jeton inconnu, fichier d'un autre utilisateur ou anonyme)
     */
    @Query("""
            DELETE FROM fichier WHERE jeton = :token AND id_utilisateur = :ownerId
            RETURNING cle_stockage, date_purge_contenu
            """)
    Optional<FileData> deleteOwnedFile(String token, Long ownerId);

    /**
     * Verrouille la ligne du fichier jusqu'à la fin de la transaction en cours (à appeler dans une
     * transaction) : une suppression concurrente du fichier attend, ou a déjà eu lieu.
     *
     * @return 1 si la ligne existe encore ; vide si le fichier a été supprimé
     */
    @Query("SELECT 1 FROM fichier WHERE id_fichier = :id FOR UPDATE")
    Optional<Integer> lockById(Long id);

}
