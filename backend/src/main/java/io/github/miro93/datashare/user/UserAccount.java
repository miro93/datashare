package io.github.miro93.datashare.user;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

/**
 * Utilisateur de DataShare (entité UTILISATEUR du MCD). L'email, le nom et le mot de passe
 * sont gérés par Keycloak : seul l'identifiant Keycloak fait le lien.
 */
@Table("utilisateur")
record UserAccount(@Id @Column("id_utilisateur") UUID id, @Column("cle_avatar") String avatarKey,
		@Column("date_creation") Instant createdAt) {
}
