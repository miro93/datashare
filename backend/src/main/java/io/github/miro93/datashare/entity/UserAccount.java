package io.github.miro93.datashare.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Utilisateur de DataShare (entité UTILISATEUR du MCD). L'email, le nom et le mot de passe
 * sont gérés par Keycloak : {@code keycloakId} fait le lien avec le compte, {@code id} est
 * la clé interne générée par la base.
 */
@Table("utilisateur")
public record UserAccount(
        @Id @Column("id_utilisateur") Long id,
        @Column("id_keycloak") UUID keycloakId,
        @Column("cle_avatar") String avatarKey,
        @Column("date_creation") Instant createdAt
) {
}
