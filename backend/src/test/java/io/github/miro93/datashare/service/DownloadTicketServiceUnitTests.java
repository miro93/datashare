package io.github.miro93.datashare.service;

import io.github.miro93.datashare.dto.DownloadTicket;
import io.github.miro93.datashare.properties.AppDownloadProperties;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class DownloadTicketServiceUnitTests {

    private static final String FILE = "Xk3f9aQ2LmZp7RtVw0YbNg";

    private static final String OTHER_FILE = "AAAAAAAAAAAAAAAAAAAAAA";

    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-02T10:00:00Z"));

    private final Clock clock = new Clock() {
        @Override
        public Instant instant() {
            return DownloadTicketServiceUnitTests.this.now.get();
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }
    };

    private final DownloadTicketService tickets = new DownloadTicketService(
            new AppDownloadProperties(Duration.ofMinutes(5), 5, Duration.ofMinutes(15)), this.clock);

    @Test
    void aTicketIsAnOpaqueRandomValueValidForAFewMinutes() {
        DownloadTicket ticket = this.tickets.issue(FILE);

        assertThat(ticket.ticket()).matches("^[A-Za-z0-9_-]{22}$").isNotEqualTo(this.tickets.issue(FILE).ticket());
        assertThat(ticket.expiresAt()).isEqualTo(Instant.parse("2026-12-02T10:05:00Z"));
    }

    @Test
    void aTicketWorksOnlyOnce() {
        String ticket = this.tickets.issue(FILE).ticket();

        assertThat(this.tickets.consume(ticket, FILE)).isTrue();
        assertThat(this.tickets.consume(ticket, FILE)).isFalse();
    }

    @Test
    void aTicketOnlyOpensTheFileItWasIssuedFor() {
        String ticket = this.tickets.issue(FILE).ticket();

        assertThat(this.tickets.consume(ticket, OTHER_FILE)).isFalse();
        // Présenté au mauvais fichier, il est perdu : pas de second essai.
        assertThat(this.tickets.consume(ticket, FILE)).isFalse();
    }

    @Test
    void anExpiredTicketIsRefused() {
        String ticket = this.tickets.issue(FILE).ticket();

        this.now.set(Instant.parse("2026-12-02T10:05:00Z"));

        assertThat(this.tickets.consume(ticket, FILE)).isFalse();
    }

    @Test
    void aTicketIsStillValidJustBeforeItsExpiry() {
        String ticket = this.tickets.issue(FILE).ticket();

        this.now.set(Instant.parse("2026-12-02T10:04:59Z"));

        assertThat(this.tickets.consume(ticket, FILE)).isTrue();
    }

    @Test
    void unknownOrMissingTicketsAreRefused() {
        assertThat(this.tickets.consume("jamais-delivre", FILE)).isFalse();
        assertThat(this.tickets.consume(null, FILE)).isFalse();
        assertThat(this.tickets.consume("", FILE)).isFalse();
    }

}
