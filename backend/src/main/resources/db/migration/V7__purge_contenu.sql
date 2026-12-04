-- La purge quotidienne ne supprime pas la ligne d'un fichier appartenant à un utilisateur (elle reste dans son
-- historique) : elle renseigne seulement date_purge_contenu. Le trigger de suppression (V3) ne voit donc pas
-- passer ce cas, alors que le contenu doit quand même partir de S3. Ce trigger met la clé de côté au moment
-- où le contenu est marqué purgé ; la suppression ultérieure de la ligne ne la remet pas en file (V3 ignore
-- les lignes déjà purgées).
-- La fonction de V3 est réutilisée : elle lit OLD.cle_stockage, identique à NEW.cle_stockage ici
-- puisque la purge ne modifie que date_purge_contenu.
CREATE TRIGGER fichier_mettre_de_cote_objet_s3_purge
    AFTER UPDATE OF date_purge_contenu ON fichier
    FOR EACH ROW
    WHEN (OLD.date_purge_contenu IS NULL AND NEW.date_purge_contenu IS NOT NULL)
    EXECUTE FUNCTION mettre_de_cote_objet_s3();
