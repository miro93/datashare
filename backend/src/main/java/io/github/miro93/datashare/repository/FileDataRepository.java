package io.github.miro93.datashare.repository;

import io.github.miro93.datashare.entity.FileData;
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
     * @return ses fichiers du plus récent au plus ancien (index idx_fichier_utilisateur)
     */
    List<FileData> findByOwnerIdOrderBySentDateDesc(Long ownerId);

}
