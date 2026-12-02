package io.github.miro93.datashare.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ClientAddressUnitTests {

    @Test
    void anIpv4AddressIsItsOwnKey() {
        assertThat(ClientAddress.rateLimitKey("203.0.113.7")).isEqualTo("203.0.113.7");
        assertThat(ClientAddress.rateLimitKey("203.0.113.7")).isNotEqualTo(ClientAddress.rateLimitKey("203.0.113.8"));
    }

    @Test
    void allIpv6AddressesOfOneSubscriberShareAKey() {
        // Un abonné reçoit un préfixe /64 entier : il peut changer d'adresse à chaque requête.
        String key = ClientAddress.rateLimitKey("2001:db8:abcd:12:0:0:0:1");

        assertThat(key).isEqualTo("2001:db8:abcd:12::/64");
        assertThat(ClientAddress.rateLimitKey("2001:db8:abcd:12:ffff:ffff:ffff:ffff")).isEqualTo(key);
        assertThat(ClientAddress.rateLimitKey("2001:0db8:abcd:0012::42")).isEqualTo(key);
        assertThat(ClientAddress.rateLimitKey("2001:db8:abcd:12::1%eth0")).isEqualTo(key);
    }

    @Test
    void differentIpv6NetworksHaveDifferentKeys() {
        assertThat(ClientAddress.rateLimitKey("2001:db8:abcd:12::1"))
                .isNotEqualTo(ClientAddress.rateLimitKey("2001:db8:abcd:13::1"));
    }

    @Test
    void anIpv4AddressWrittenInIpv6IsTreatedAsIpv4() {
        assertThat(ClientAddress.rateLimitKey("::ffff:203.0.113.7")).isEqualTo("203.0.113.7");
    }

    @Test
    void theLoopbackAddressesKeepAKey() {
        assertThat(ClientAddress.rateLimitKey("127.0.0.1")).isEqualTo("127.0.0.1");
        assertThat(ClientAddress.rateLimitKey("0:0:0:0:0:0:0:1")).isEqualTo("0:0:0:0::/64");
    }

    @Test
    void anUnreadableAddressIsKeptAsIs() {
        assertThat(ClientAddress.rateLimitKey("pas:une:adresse")).isEqualTo("pas:une:adresse");
        assertThat(ClientAddress.rateLimitKey(null)).isNull();
    }

}
