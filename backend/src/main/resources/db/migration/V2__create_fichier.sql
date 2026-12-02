-- Entité UTILISATEUR du MCD (docs/mcd.md). Le compte lui-même vit dans Keycloak :
-- id_keycloak fait le lien avec lui, id_utilisateur est la clé interne référencée par les autres tables.
CREATE TABLE fichier (
    id_fichier BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    jeton UUID NOT NULL UNIQUE,
    nom_original VARCHAR NOT NULL,
    type_mime VARCHAR,
    taille_octets INTEGER,
    cle_stockage VARCHAR NOT NULL,
    hash_mot_de_passe VARCHAR,
    date_envoi TIMESTAMPTZ NOT NULL DEFAULT now(),
    date_expiration TIMESTAMPTZ NOT NULL DEFAULT now() + INTERVAL '7 days',
    date_purge_contenu TIMESTAMPTZ NOT NULL DEFAULT now() + INTERVAL '1 month'
)
