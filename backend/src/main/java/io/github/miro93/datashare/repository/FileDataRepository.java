package io.github.miro93.datashare.repository;

import io.github.miro93.datashare.entity.FileData;
import org.springframework.data.repository.CrudRepository;

public interface FileDataRepository extends CrudRepository<FileData, Long> {
}
