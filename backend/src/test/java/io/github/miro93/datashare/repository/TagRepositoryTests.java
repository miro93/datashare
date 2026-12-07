package io.github.miro93.datashare.repository;

import io.github.miro93.datashare.TestcontainersConfiguration;
import io.github.miro93.datashare.util.TagLabels;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tags d'un utilisateur et liens avec ses fichiers, face à un vrai PostgreSQL.
 */
@Tag("integration")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class TagRepositoryTests {

    @Autowired
    private TagRepository repository;

    @Autowired
    private JdbcClient jdbc;

    private long userA;
    private long userB;

    @AfterEach
    void clean() {
        // Les tags partent avec leur utilisateur (CASCADE), les liens avec leur fichier.
        jdbc.sql("DELETE FROM utilisateur").update();
        jdbc.sql("DELETE FROM fichier").update();
        jdbc.sql("DELETE FROM objet_a_supprimer").update();
    }

    @BeforeEach
    void createUsers() {
        clean();
        userA = createUser();
        userB = createUser();
    }

    private long createUser() {
        return jdbc.sql("INSERT INTO utilisateur (id_keycloak) VALUES (?) RETURNING id_utilisateur")
                .param(UUID.randomUUID()).query(Long.class).single();
    }

    private long createFile(long ownerId) {
        return jdbc.sql("INSERT INTO fichier (jeton, nom_original, type_mime, taille_octets, cle_stockage, "
                        + "id_utilisateur) VALUES (?, 'a.txt', 'text/plain', 5, ?, ?) RETURNING id_fichier")
                .param(UUID.randomUUID()).param(UUID.randomUUID().toString()).param(ownerId)
                .query(Long.class).single();
    }

    private int tagRows(long ownerId) {
        return jdbc.sql("SELECT count(*) FROM tag WHERE id_utilisateur = ?").param(ownerId)
                .query(Integer.class).single();
    }

    @Test
    void sameLabelInAnotherCaseReusesTheFirstSpelling() {
        final long first = repository.findOrCreate(userA, "Factures");
        final long second = repository.findOrCreate(userA, "FACTURES");

        assertThat(second).isEqualTo(first);
        assertThat(repository.labelsOf(userA)).containsExactly("Factures");
    }

    @Test
    void twoUsersHaveSeparateTags() {
        final long forA = repository.findOrCreate(userA, "factures");
        final long forB = repository.findOrCreate(userB, "factures");

        assertThat(forB).isNotEqualTo(forA);
    }

    @Test
    void replaceLinksAddsThenRemoves() {
        final long file = createFile(userA);
        final long t1 = repository.findOrCreate(userA, "t1");
        final long t2 = repository.findOrCreate(userA, "t2");
        final long t3 = repository.findOrCreate(userA, "t3");
        repository.replaceLinks(file, List.of(t1, t2));

        repository.replaceLinks(file, List.of(t2, t3));

        assertThat(repository.labelsByFile(List.of(file))).containsEntry(file, List.of("t2", "t3"));
        // t1 n'est plus porté par aucun fichier : le trigger l'a supprimé.
        assertThat(repository.labelsOf(userA)).containsExactly("t2", "t3");
    }

    @Test
    void aTagWithoutFilesIsDeleted() {
        final long file = createFile(userA);
        repository.replaceLinks(file, List.of(repository.findOrCreate(userA, "seul")));

        repository.replaceLinks(file, List.of());

        assertThat(repository.labelsOf(userA)).isEmpty();
        assertThat(tagRows(userA)).isZero();
    }

    @Test
    void deletingTheFileDeletesItsOrphanTags() {
        final long file = createFile(userA);
        final long other = createFile(userA);
        final long orphan = repository.findOrCreate(userA, "orphelin");
        final long shared = repository.findOrCreate(userA, "partage");
        repository.replaceLinks(file, List.of(orphan, shared));
        repository.replaceLinks(other, List.of(shared));

        jdbc.sql("DELETE FROM fichier WHERE id_fichier = ?").param(file).update();

        assertThat(repository.labelsOf(userA)).containsExactly("partage");
    }

    @Test
    void deletingTheAccountDeletesItsTags() {
        final long file = createFile(userA);
        repository.replaceLinks(file, List.of(repository.findOrCreate(userA, "x")));

        jdbc.sql("DELETE FROM utilisateur WHERE id_utilisateur = ?").param(userA).update();

        assertThat(tagRows(userA)).isZero();
    }

    @Test
    void labelsAreSortedIgnoringCase() {
        final long file = createFile(userA);
        repository.replaceLinks(file, List.of(
                repository.findOrCreate(userA, "b"),
                repository.findOrCreate(userA, "A"),
                repository.findOrCreate(userA, "c")));

        assertThat(repository.labelsOf(userA)).containsExactly("A", "b", "c");
        assertThat(repository.labelsByFile(List.of(file))).containsEntry(file, List.of("A", "b", "c"));
    }

    @Test
    void theOrphanCleanupLocksTagsInAFixedOrder() {
        // Issue #33 : deux nettoyages concurrents ne peuvent pas s'interbloquer.
        String definition = jdbc.sql("SELECT pg_get_functiondef('supprimer_tags_orphelins'::regproc)")
                .query(String.class)
                .single();

        assertThat(definition).contains("ORDER BY id_tag FOR UPDATE");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ΟΔΟΣ", "İzmir", "Été", "STRASSE", "Ǆ"})
    void theJavaLowerCaseMatchesTheLowerOfTheUniqueIndex(String label) {
        // Issue #30 : la fusion des doublons côté Java suit la règle de l'index unique.
        String lower = jdbc.sql("SELECT lower(?)").param(label).query(String.class).single();

        assertThat(TagLabels.lowerCase(label)).isEqualTo(lower);
    }

}
