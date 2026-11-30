package io.github.miro93.datashare.user;

import java.util.UUID;

import org.springframework.data.jdbc.repository.query.Modifying;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;

interface UserAccountRepository extends CrudRepository<UserAccount, UUID> {

	/**
	 * Crée l'utilisateur à sa première requête authentifiée. L'opération est atomique :
	 * deux requêtes simultanées du même utilisateur ne créent qu'une seule ligne.
	 */
	@Modifying
	@Query("INSERT INTO utilisateur (id_utilisateur) VALUES (:id) ON CONFLICT (id_utilisateur) DO NOTHING")
	void createIfAbsent(UUID id);

}
