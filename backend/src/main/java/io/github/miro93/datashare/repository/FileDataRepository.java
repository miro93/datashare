package io.github.miro93.datashare.repository;

import io.github.miro93.datashare.entity.FileData;
import org.springframework.data.repository.CrudRepository;

import java.util.Optional;

public interface FileDataRepository extends CrudRepository<FileData, Long> {

    /**
     * @param token jeton public du fichier (colonne jeton, unique)
     */
    Optional<FileData> findByToken(String token);

}
