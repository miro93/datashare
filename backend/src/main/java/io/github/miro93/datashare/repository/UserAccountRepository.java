package io.github.miro93.datashare.repository;

import io.github.miro93.datashare.entity.UserAccount;
import org.springframework.data.jdbc.repository.query.Modifying;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;

import java.util.Optional;
import java.util.UUID;

public interface UserAccountRepository extends CrudRepository<UserAccount, Long> {

    Optional<UserAccount> findByKeycloakId(UUID keycloakId);

    /**
     * Crée l'utilisateur à sa première requête authentifiée. L'opération est atomique :
     * deux requêtes simultanées du même utilisateur ne créent qu'une seule ligne.
     */
    @Modifying
    @Query("INSERT INTO utilisateur (id_keycloak) VALUES (:keycloakId) ON CONFLICT (id_keycloak) DO NOTHING")
    void createIfAbsent(UUID keycloakId);

}
