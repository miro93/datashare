package io.github.miro93.datashare.filter;

import io.github.miro93.datashare.TestcontainersConfiguration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Tag("integration")
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "datashare.rate-limit.requests-per-minute=3")
@AutoConfigureMockMvc
class RateLimitFilterTests {

    @Autowired
    private MockMvc mvc;

    @Test
    void requestsOverTheLimitAreRejectedPerIp() throws Exception {
        for (int i = 0; i < 3; i++) {
            this.mvc.perform(get("/api/v1/files").with(request -> {
                request.setRemoteAddr("203.0.113.7");
                return request;
            })).andExpect(status().isUnauthorized());
        }
        this.mvc.perform(get("/api/v1/files").with(request -> {
                    request.setRemoteAddr("203.0.113.7");
                    return request;
                })).andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.detail").value("Trop de requêtes depuis cette adresse IP"));

        // Une autre adresse IP garde son propre quota.
        this.mvc.perform(get("/api/v1/files").with(request -> {
            request.setRemoteAddr("203.0.113.8");
            return request;
        })).andExpect(status().isUnauthorized());
    }

    @Test
    void healthIsNeverRateLimited() throws Exception {
        for (int i = 0; i < 10; i++) {
            this.mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        }
    }

}
