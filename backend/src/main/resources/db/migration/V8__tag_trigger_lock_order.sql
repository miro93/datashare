-- Issue #33 : le trigger de nettoyage des tags (V6) verrouille désormais les tags dans un ordre fixe.
-- Deux nettoyages concurrents ne peuvent plus s'interbloquer entre eux. Un interblocage avec une pose de
-- tags (verrouillés dans l'ordre de saisie) reste possible mais très improbable : l'application rejoue
-- alors la transaction annulée par PostgreSQL (TagService.inTransactionWithRetry, SQLState 40P01).
CREATE OR REPLACE FUNCTION supprimer_tags_orphelins() RETURNS trigger AS $$
BEGIN
    PERFORM 1 FROM tag WHERE id_tag IN (SELECT id_tag FROM supprimes) ORDER BY id_tag FOR UPDATE;
    DELETE FROM tag t
    WHERE t.id_tag IN (SELECT id_tag FROM supprimes)
      AND NOT EXISTS (SELECT 1 FROM fichier_tag ft WHERE ft.id_tag = t.id_tag);
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;
