-- Entités TAG et association PORTE du MCD (docs/mcd.md).
-- Un tag appartient à un utilisateur : supprimer l'utilisateur supprime ses tags (CASCADE).
CREATE TABLE tag (
    id_tag         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    id_utilisateur BIGINT NOT NULL REFERENCES utilisateur (id_utilisateur) ON DELETE CASCADE,
    libelle        VARCHAR NOT NULL
);

-- Un libellé est unique par utilisateur, sans tenir compte de la casse. L'index sert aussi de recherche par utilisateur.
CREATE UNIQUE INDEX idx_tag_utilisateur_libelle ON tag (id_utilisateur, lower(libelle));

-- Un fichier porte un tag au plus une fois. Les liens partent avec le fichier ou le tag (CASCADE).
CREATE TABLE fichier_tag (
    id_fichier BIGINT NOT NULL REFERENCES fichier (id_fichier) ON DELETE CASCADE,
    id_tag     BIGINT NOT NULL REFERENCES tag (id_tag) ON DELETE CASCADE,
    PRIMARY KEY (id_fichier, id_tag)
);

-- PostgreSQL n'indexe pas les clés étrangères : la clé primaire couvre id_fichier, pas id_tag.
CREATE INDEX idx_fichier_tag_tag ON fichier_tag (id_tag);

-- Un tag qui n'est plus porté par aucun fichier est supprimé.
-- Niveau instruction : une suppression de plusieurs liens (ou d'un fichier) ne lance qu'un seul nettoyage.
CREATE FUNCTION supprimer_tags_orphelins() RETURNS trigger AS $$
BEGIN
    DELETE FROM tag t
    WHERE t.id_tag IN (SELECT id_tag FROM supprimes)
      AND NOT EXISTS (SELECT 1 FROM fichier_tag ft WHERE ft.id_tag = t.id_tag);
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER fichier_tag_supprimer_tags_orphelins
    AFTER DELETE ON fichier_tag
    REFERENCING OLD TABLE AS supprimes
    FOR EACH STATEMENT
    EXECUTE FUNCTION supprimer_tags_orphelins();
