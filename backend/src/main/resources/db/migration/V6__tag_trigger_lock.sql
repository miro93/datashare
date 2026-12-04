-- Nettoyage des tags orphelins (V5) sans course avec une pose de lien concurrente.
-- Une autre requête peut retrouver un tag (findOrCreate, qui verrouille sa ligne) puis le lier à un fichier
-- pendant que ce trigger juge le tag orphelin. On verrouille d'abord les tags concernés : si une autre
-- transaction les tient, on attend qu'elle se termine. En READ COMMITTED, chaque instruction plpgsql prend
-- un nouvel instantané : le DELETE qui suit voit donc les liens qu'elle a validés et garde ces tags.
CREATE OR REPLACE FUNCTION supprimer_tags_orphelins() RETURNS trigger AS $$
BEGIN
    PERFORM 1 FROM tag WHERE id_tag IN (SELECT id_tag FROM supprimes) FOR UPDATE;
    DELETE FROM tag t
    WHERE t.id_tag IN (SELECT id_tag FROM supprimes)
      AND NOT EXISTS (SELECT 1 FROM fichier_tag ft WHERE ft.id_tag = t.id_tag);
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;
