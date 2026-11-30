-- Entité UTILISATEUR du MCD (docs/mcd.md). Le compte lui-même vit dans Keycloak :
-- id_keycloak fait le lien avec lui, id_utilisateur est la clé interne référencée par les autres tables.
CREATE TABLE utilisateur (
    id_utilisateur BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    id_keycloak    UUID NOT NULL UNIQUE,
    cle_avatar     VARCHAR(255),
    date_creation  TIMESTAMPTZ NOT NULL DEFAULT now()
);
