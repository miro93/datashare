package io.github.miro93.datashare.util;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ClientAddress {

    /**
     * Clé sous laquelle compter les requêtes d'un client pour les limitations par adresse IP.
     * En IPv4, c'est l'adresse. En IPv6, c'est le préfixe /64 : un abonné dispose de toutes
     * les adresses de son préfixe et contournerait la limite en en changeant à chaque requête.
     *
     * @param remoteAddr adresse du client, telle que renvoyée par {@code getRemoteAddr()}
     */
    public static String rateLimitKey(String remoteAddr) {
        // Sans « : », ce n'est pas de l'IPv6 ; on évite aussi toute résolution de nom.
        if (remoteAddr == null || remoteAddr.indexOf(':') < 0) {
            return remoteAddr;
        }
        try {
            final int zone = remoteAddr.indexOf('%');
            final InetAddress address = InetAddress.getByName(zone < 0 ? remoteAddr : remoteAddr.substring(0, zone));
            if (!(address instanceof Inet6Address)) {
                return address.getHostAddress();
            }
            final byte[] bytes = address.getAddress();
            final StringBuilder prefix = new StringBuilder();
            for (int i = 0; i < 8; i += 2) {
                prefix.append(Integer.toHexString((bytes[i] & 0xff) << 8 | bytes[i + 1] & 0xff)).append(':');
            }
            return prefix.append(":/64").toString();
        } catch (UnknownHostException e) {
            return remoteAddr;
        }
    }

}
