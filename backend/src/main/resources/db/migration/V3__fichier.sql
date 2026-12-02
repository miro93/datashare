-- taille_octets : INTEGER plafonne à ~2 Go.
-- date_purge_contenu : renseignée par la purge (docs/mcd.md), donc vide tant que le contenu existe.
ALTER TABLE fichier
    ALTER COLUMN taille_octets TYPE BIGINT,
    ALTER COLUMN date_purge_contenu DROP DEFAULT,
    ALTER COLUMN date_purge_contenu DROP NOT NULL;

-- Les lignes existantes ont reçu l'ancien défaut (now() + 1 mois) : sans ça elles passeraient pour déjà purgées.
UPDATE fichier SET date_purge_contenu = NULL;

CREATE INDEX idx_fichier_a_purger ON fichier (date_expiration)
    WHERE date_purge_contenu IS NULL;

-- Association DÉPOSE : propriétaire du fichier, vide pour un dépôt anonyme.
-- Supprimer un utilisateur supprime ses fichiers (CASCADE).
ALTER TABLE fichier
    ADD COLUMN id_utilisateur BIGINT REFERENCES utilisateur (id_utilisateur) ON DELETE CASCADE;

-- Historique d'un utilisateur, du plus récent au plus ancien. PostgreSQL n'indexe pas les clés étrangères.
CREATE INDEX idx_fichier_utilisateur ON fichier (id_utilisateur, date_envoi DESC);

-- Objets S3 mis de côté : le CASCADE supprime les lignes sans passer par l'application,
-- on garde donc ici les clés dont le contenu reste à supprimer dans S3.
CREATE TABLE objet_a_supprimer (
    id_objet     BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    cle_stockage VARCHAR NOT NULL,
    date_demande TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE FUNCTION mettre_de_cote_objet_s3() RETURNS trigger AS $$
BEGIN
    INSERT INTO objet_a_supprimer (cle_stockage) VALUES (OLD.cle_stockage);
    RETURN OLD;
END;
$$ LANGUAGE plpgsql;

-- Seulement si le contenu existe encore : une ligne déjà purgée n'a plus rien dans S3.
CREATE TRIGGER fichier_mettre_de_cote_objet_s3
    AFTER DELETE ON fichier
    FOR EACH ROW
    WHEN (OLD.date_purge_contenu IS NULL)
    EXECUTE FUNCTION mettre_de_cote_objet_s3();
