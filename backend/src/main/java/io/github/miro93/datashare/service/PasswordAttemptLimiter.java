package io.github.miro93.datashare.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.github.miro93.datashare.config.CaffeineRuntimeHints;
import io.github.miro93.datashare.exception.DownloadExceptions;
import io.github.miro93.datashare.properties.AppDownloadProperties;
import io.github.miro93.datashare.util.ClientAddress;
import org.springframework.context.annotation.ImportRuntimeHints;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Limite les essais de mot de passe ratés sur un fichier, par adresse IP et par fichier,
 * pour qu'un mot de passe ne puisse pas être deviné par essais successifs.
 */
@Component
@ImportRuntimeHints(CaffeineRuntimeHints.class)
public class PasswordAttemptLimiter {

    // ponytail: compteurs en mémoire, valables pour une seule instance de l'API (voir RateLimitFilter).
    private final Cache<String, Bucket> buckets;

    private final int maxFailures;

    private final Duration window;

    public PasswordAttemptLimiter(AppDownloadProperties properties) {
        this.maxFailures = properties.passwordMaxFailures();
        this.window = properties.passwordFailureWindow();
        this.buckets = Caffeine.newBuilder().maximumSize(100_000).expireAfterAccess(this.window).build();
    }

    /**
     * À appeler avant de vérifier un mot de passe. L'essai est compté d'avance, ce qui
     * empêche des requêtes simultanées de dépasser la limite ; il est rendu par
     * {@link #attemptSucceeded} si le mot de passe est le bon.
     *
     * @throws DownloadExceptions.TooManyAttempts si les essais sont épuisés
     */
    public void beforeAttempt(String ip, String fileToken) {
        ConsumptionProbe probe = bucket(ip, fileToken).tryConsumeAndReturnRemaining(1);
        if (!probe.isConsumed()) {
            throw new DownloadExceptions.TooManyAttempts(
                    Math.max(1, Duration.ofNanos(probe.getNanosToWaitForRefill()).toSeconds()));
        }
    }

    public void attemptSucceeded(String ip, String fileToken) {
        bucket(ip, fileToken).addTokens(1);
    }

    private Bucket bucket(String ip, String fileToken) {
        // En IPv6, la limite porte sur le préfixe /64 du client (voir ClientAddress).
        return this.buckets.get(ClientAddress.rateLimitKey(ip) + "|" + fileToken, key -> Bucket.builder()
                .addLimit(limit -> limit.capacity(this.maxFailures).refillIntervally(this.maxFailures, this.window))
                .build());
    }

}
