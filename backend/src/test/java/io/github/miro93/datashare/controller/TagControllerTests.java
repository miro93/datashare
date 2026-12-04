package io.github.miro93.datashare.controller;

import io.github.miro93.datashare.TestcontainersConfiguration;
import io.github.miro93.datashare.repository.TagRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** GET /api/v1/tags : les tags de l'utilisateur connecté, PostgreSQL réel. */
@Tag("integration")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class TagControllerTests {

    private static final String TAGS = "/api/v1/tags";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private TagRepository tagRepository;

    private long createUser(UUID keycloakId) {
        return this.jdbc.sql("INSERT INTO utilisateur (id_keycloak) VALUES (?) RETURNING id_utilisateur")
                .param(keycloakId).query(Long.class).single();
    }

    private void tagAFile(long ownerId, String... labels) {
        String token = UUID.randomUUID().toString().replace("-", "").substring(0, 22);
        Instant now = Instant.now();
        long fileId = this.jdbc.sql("INSERT INTO fichier (jeton, nom_original, type_mime, taille_octets, "
                        + "cle_stockage, date_envoi, date_expiration, id_utilisateur) "
                        + "VALUES (?, 'f.txt', 'text/plain', 5, ?, ?, ?, ?) RETURNING id_fichier")
                .param(token).param(UUID.randomUUID().toString()).param(Timestamp.from(now))
                .param(Timestamp.from(now.plus(1, ChronoUnit.DAYS))).param(ownerId)
                .query(Long.class).single();
        this.tagRepository.replaceLinks(fileId,
                java.util.Arrays.stream(labels).map(label -> this.tagRepository.findOrCreate(ownerId, label)).toList());
    }

    @Test
    void tagsListsTheUsersTagsOnly() throws Exception {
        UUID a = UUID.randomUUID();
        long ownerA = createUser(a);
        long ownerB = createUser(UUID.randomUUID());
        tagAFile(ownerA, "beta", "Alpha");
        tagAFile(ownerB, "secret");

        this.mvc.perform(get(TAGS).with(jwt().jwt(j -> j.subject(a.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0]").value("Alpha"))
                .andExpect(jsonPath("$[1]").value("beta"));
    }

    @Test
    void tagsWithoutJwtIsRefused() throws Exception {
        this.mvc.perform(get(TAGS)).andExpect(status().isUnauthorized());
    }

    @Test
    void tagsForAUserWithoutAccountIsEmpty() throws Exception {
        UUID stranger = UUID.randomUUID();

        this.mvc.perform(get(TAGS).with(jwt().jwt(j -> j.subject(stranger.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        List<Long> rows = this.jdbc.sql("SELECT id_utilisateur FROM utilisateur WHERE id_keycloak = ?")
                .param(stranger).query(Long.class).list();
        assertThat(rows).isEmpty();
    }
}
