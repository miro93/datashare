-- Entité UTILISATEUR du MCD (docs/mcd.md). Le compte lui-même vit dans Keycloak.
CREATE TABLE utilisateur (
    id_utilisateur UUID PRIMARY KEY,
    cle_avatar     VARCHAR(255),
    date_creation  TIMESTAMPTZ NOT NULL DEFAULT now()
);
