package io.github.miro93.datashare.service;

import io.github.miro93.datashare.exception.DownloadExceptions;
import io.github.miro93.datashare.properties.AppDownloadProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PasswordAttemptLimiterUnitTests {

    private static final String FILE = "Xk3f9aQ2LmZp7RtVw0YbNg";

    private static final String OTHER_FILE = "AAAAAAAAAAAAAAAAAAAAAA";

    private final PasswordAttemptLimiter limiter = new PasswordAttemptLimiter(
            new AppDownloadProperties(Duration.ofMinutes(5), 3, Duration.ofMinutes(15)));

    private void fail(String ip, String file, int times) {
        for (int i = 0; i < times; i++) {
            this.limiter.beforeAttempt(ip, file);
        }
    }

    @Test
    void attemptsAreRefusedOnceTheFailuresAreUsedUp() {
        fail("203.0.113.7", FILE, 3);

        assertThatThrownBy(() -> this.limiter.beforeAttempt("203.0.113.7", FILE))
                .isInstanceOfSatisfying(DownloadExceptions.TooManyAttempts.class, refusal -> {
                    long retryAfter = Long.parseLong(refusal.getHeaders().getFirst(HttpHeaders.RETRY_AFTER));
                    org.assertj.core.api.Assertions.assertThat(retryAfter).isBetween(1L, 15 * 60L);
                });
    }

    @Test
    void aSuccessfulAttemptDoesNotCount() {
        for (int i = 0; i < 10; i++) {
            this.limiter.beforeAttempt("203.0.113.7", FILE);
            this.limiter.attemptSucceeded("203.0.113.7", FILE);
        }

        assertThatCode(() -> fail("203.0.113.7", FILE, 3)).doesNotThrowAnyException();
    }

    @Test
    void theLimitIsPerAddressAndPerFile() {
        fail("203.0.113.7", FILE, 3);

        assertThatCode(() -> this.limiter.beforeAttempt("203.0.113.8", FILE)).doesNotThrowAnyException();
        assertThatCode(() -> this.limiter.beforeAttempt("203.0.113.7", OTHER_FILE)).doesNotThrowAnyException();
    }

    @Test
    void changingIpv6AddressInsideTheSameNetworkDoesNotGiveNewAttempts() {
        fail("2001:db8:abcd:12::1", FILE, 3);

        assertThatThrownBy(() -> this.limiter.beforeAttempt("2001:db8:abcd:12::2", FILE))
                .isInstanceOf(DownloadExceptions.TooManyAttempts.class);
        assertThatCode(() -> this.limiter.beforeAttempt("2001:db8:abcd:13::1", FILE)).doesNotThrowAnyException();
    }

}
