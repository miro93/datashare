package io.github.miro93.datashare.filter;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitFilterUnitTests {

    private final RateLimitFilter filter = new RateLimitFilter(2);

    private MockHttpServletResponse request(String ip, String uri) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
        request.setRemoteAddr(ip);
        MockHttpServletResponse response = new MockHttpServletResponse();
        this.filter.doFilter(request, response, new MockFilterChain());
        return response;
    }

    @Test
    void requestsUnderTheLimitReachTheApplication() throws Exception {
        assertThat(request("198.51.100.1", "/api/v1/me").getStatus()).isEqualTo(200);
        assertThat(request("198.51.100.1", "/api/v1/me").getStatus()).isEqualTo(200);
    }

    @Test
    void theRequestOverTheLimitGetsA429WithRetryAfterAndAProblemBody() throws Exception {
        request("198.51.100.2", "/api/v1/me");
        request("198.51.100.2", "/api/v1/me");
        MockHttpServletResponse rejected = request("198.51.100.2", "/api/v1/me");

        assertThat(rejected.getStatus()).isEqualTo(429);
        assertThat(Long.parseLong(rejected.getHeader("Retry-After"))).isPositive();
        assertThat(rejected.getContentType()).startsWith("application/problem+json");
        assertThat(rejected.getCharacterEncoding()).isEqualTo("UTF-8");
        assertThat(rejected.getContentAsString()).contains("\"status\":429").contains("Trop de requêtes");
    }

    @Test
    void eachIpAddressHasItsOwnQuota() throws Exception {
        request("198.51.100.3", "/api/v1/me");
        request("198.51.100.3", "/api/v1/me");
        assertThat(request("198.51.100.3", "/api/v1/me").getStatus()).isEqualTo(429);
        assertThat(request("198.51.100.4", "/api/v1/me").getStatus()).isEqualTo(200);
    }

    @Test
    void theHealthEndpointIsNeverLimited() throws Exception {
        for (int i = 0; i < 5; i++) {
            assertThat(request("198.51.100.5", "/actuator/health").getStatus()).isEqualTo(200);
        }
    }

}
