-- Issue #26 : une clé dont la suppression échoue toujours ne doit plus bloquer la file.
-- Chaque échec incrémente tentatives et reporte prochain_essai (1 min, 2, 4… plafonné à 1 jour) ;
-- la file est lue par prochain_essai, donc les autres clés passent devant.
ALTER TABLE objet_a_supprimer
    ADD COLUMN tentatives     INTEGER     NOT NULL DEFAULT 0,
    ADD COLUMN prochain_essai TIMESTAMPTZ NOT NULL DEFAULT now();

CREATE INDEX idx_objet_a_supprimer_prochain_essai ON objet_a_supprimer (prochain_essai, id_objet);
