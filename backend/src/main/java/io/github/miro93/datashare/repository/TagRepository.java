package io.github.miro93.datashare.repository;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tags d'un utilisateur et leurs liens avec ses fichiers (tables tag et fichier_tag).
 * <p>
 * Les méthodes ne sont pas transactionnelles : c'est à l'appelant d'englober les écritures.
 */
@Repository
public class TagRepository {

    private final JdbcClient jdbc;

    public TagRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Renvoie l'identifiant du tag de l'utilisateur portant ce libellé, sans tenir compte de la casse,
     * en le créant au besoin. Un tag existant garde son écriture d'origine.
     */
    public long findOrCreate(long ownerId, String label) {
        // Le DO UPDATE sans effet sert à ce que RETURNING renvoie aussi la ligne existante.
        return this.jdbc.sql("""
                        INSERT INTO tag (id_utilisateur, libelle) VALUES (:ownerId, :label)
                        ON CONFLICT (id_utilisateur, lower(libelle)) DO UPDATE SET libelle = tag.libelle
                        RETURNING id_tag
                        """)
                .param("ownerId", ownerId)
                .param("label", label)
                .query(Long.class)
                .single();
    }

    /**
     * Remplace les tags d'un fichier par ceux de la liste. Les liens manquants sont ajoutés avant que les
     * autres soient retirés ; les tags devenus orphelins sont supprimés par le trigger.
     */
    public void replaceLinks(long fileId, Collection<Long> tagIds) {
        for (Long tagId : tagIds) {
            this.jdbc.sql("INSERT INTO fichier_tag (id_fichier, id_tag) VALUES (?, ?) ON CONFLICT DO NOTHING")
                    .param(fileId)
                    .param(tagId)
                    .update();
        }
        if (tagIds.isEmpty()) {
            this.jdbc.sql("DELETE FROM fichier_tag WHERE id_fichier = ?").param(fileId).update();
        } else {
            this.jdbc.sql("DELETE FROM fichier_tag WHERE id_fichier = :fileId AND id_tag NOT IN (:tagIds)")
                    .param("fileId", fileId)
                    .param("tagIds", tagIds)
                    .update();
        }
    }

    /**
     * Libellés de chaque fichier, triés sans tenir compte de la casse. Un fichier sans tag est absent du résultat.
     */
    public Map<Long, List<String>> labelsByFile(Collection<Long> fileIds) {
        final Map<Long, List<String>> labels = new LinkedHashMap<>();
        if (fileIds.isEmpty()) {
            return labels;
        }
        this.jdbc.sql("""
                        SELECT ft.id_fichier, t.libelle FROM fichier_tag ft
                        JOIN tag t ON t.id_tag = ft.id_tag
                        WHERE ft.id_fichier IN (:fileIds)
                        ORDER BY lower(t.libelle), t.libelle
                        """)
                .param("fileIds", fileIds)
                .query((rs, rowNum) -> Map.entry(rs.getLong("id_fichier"), rs.getString("libelle")))
                .list()
                .forEach(entry -> labels.computeIfAbsent(entry.getKey(), id -> new ArrayList<>())
                        .add(entry.getValue()));
        return labels;
    }

    /**
     * Tous les tags de l'utilisateur, triés sans tenir compte de la casse.
     */
    public List<String> labelsOf(long ownerId) {
        return this.jdbc.sql("SELECT libelle FROM tag WHERE id_utilisateur = ? ORDER BY lower(libelle), libelle")
                .param(ownerId)
                .query(String.class)
                .list();
    }

}
