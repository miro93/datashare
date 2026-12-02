package io.github.miro93.datashare.controller;

import io.github.miro93.datashare.TestcontainersConfiguration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class ProfileControllerTests {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void profileRequiresAuthentication() throws Exception {
        this.mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void profileComesFromTheTokenAndCreatesTheUserOnce() throws Exception {
        UUID id = UUID.randomUUID();
        for (int i = 0; i < 2; i++) {
            this.mvc
                    .perform(get("/api/v1/me")
                            .with(jwt().jwt(token -> token.subject(id.toString()).claim("email", "claire@example.org"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(id.toString()))
                    .andExpect(jsonPath("$.email").value("claire@example.org"))
                    .andExpect(jsonPath("$.hasAvatar").value(false))
                    .andExpect(jsonPath("$.firstName").doesNotExist());
        }
        assertThat(this.jdbc.sql("SELECT count(*) FROM utilisateur WHERE id_keycloak = ?")
                .param(id)
                .query(Long.class)
                .single()).isEqualTo(1);
    }

    @Test
    void namesAreReturnedWhenTheTokenCarriesThem() throws Exception {
        this.mvc
                .perform(get("/api/v1/me").with(jwt().jwt(token -> token.subject(UUID.randomUUID().toString())
                        .claim("email", "claire@example.org")
                        .claim("given_name", "Claire")
                        .claim("family_name", "Marie"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Claire"))
                .andExpect(jsonPath("$.lastName").value("Marie"));
    }

}
