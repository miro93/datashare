package io.github.miro93.datashare.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.miro93.datashare.config.CaffeineRuntimeHints;
import io.github.miro93.datashare.dto.DownloadTicket;
import io.github.miro93.datashare.properties.AppDownloadProperties;
import io.github.miro93.datashare.util.TokenGenerator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.ImportRuntimeHints;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Tickets de téléchargement : après la vérification du mot de passe, le destinataire reçoit
 * un ticket à usage unique, valable quelques minutes, qu'il échange contre le contenu. Le
 * mot de passe ne circule ainsi jamais dans une adresse.
 */
@Service
@ImportRuntimeHints(CaffeineRuntimeHints.class)
public class DownloadTicketService {

    private record Ticket(String fileToken, Instant expiresAt) {
    }

    // ponytail: tickets en mémoire, perdus au redémarrage et valables pour une seule instance
    // de l'API ; passer à un stockage partagé si l'API est répliquée.
    // La taille est bornée pour qu'un flot de demandes ne puisse pas épuiser la mémoire.
    // Toute nouvelle forme de cache Caffeine doit être déclarée dans CaffeineRuntimeHints.
    private final Cache<String, Ticket> tickets;

    private final Duration lifetime;

    private final Clock clock;

    @Autowired
    public DownloadTicketService(AppDownloadProperties properties) {
        this(properties, Clock.systemUTC());
    }

    DownloadTicketService(AppDownloadProperties properties, Clock clock) {
        this.lifetime = properties.ticketLifetime();
        this.clock = clock;
        this.tickets = Caffeine.newBuilder().maximumSize(100_000).expireAfterWrite(this.lifetime).build();
    }

    /**
     * @param fileToken jeton du fichier que ce ticket permettra de télécharger, et lui seul
     */
    public DownloadTicket issue(String fileToken) {
        String value = TokenGenerator.newToken();
        Instant expiresAt = this.clock.instant().plus(this.lifetime);
        this.tickets.put(value, new Ticket(fileToken, expiresAt));
        return new DownloadTicket(value, expiresAt);
    }

    /**
     * Utilise le ticket : qu'il soit accepté ou non, il ne servira plus.
     *
     * @return vrai si le ticket existe, n'a pas expiré et a été délivré pour ce fichier
     */
    public boolean consume(String ticket, String fileToken) {
        if (ticket == null) {
            return false;
        }
        // Retrait atomique : deux requêtes simultanées ne peuvent pas utiliser le même ticket.
        Ticket found = this.tickets.asMap().remove(ticket);
        return found != null && found.fileToken().equals(fileToken) && this.clock.instant().isBefore(found.expiresAt());
    }

}
