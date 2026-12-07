package io.github.miro93.datashare.service;

import io.github.miro93.datashare.repository.PendingDeletionRepository;
import io.github.miro93.datashare.repository.PendingDeletionRepository.Outcome;
import io.github.miro93.datashare.repository.PendingDeletionRepository.PendingDeletion;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * Supprime du stockage S3 les objets mis de côté dans la file objet_a_supprimer
 * (suppression en cascade d'un fichier ou d'un compte, ou suppression ayant échoué).
 * <p>
 * Deux protections (issue #26) : une clé en échec est reportée de plus en plus loin par la file, et un
 * circuit breaker arrête le passage quand le stockage lui-même est en panne, sans pénaliser les clés
 * restantes ni remplir les journaux.
 */
@Component
@Slf4j
public class StorageCleanupJob {

    static final int BATCH_SIZE = 100;

    /** Nombre d'essais à partir duquel une clé en échec est signalée. */
    static final int REPORTED_ATTEMPTS = 10;

    /**
     * Le circuit s'ouvre après 5 échecs sur les 5 derniers appels et reste ouvert 10 minutes : moins que
     * l'intervalle de la tâche (15 min), le passage suivant commence donc par un seul appel de test.
     */
    private static final CircuitBreakerConfig STORAGE_CIRCUIT = CircuitBreakerConfig.custom()
            .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
            .slidingWindowSize(5)
            .minimumNumberOfCalls(5)
            .failureRateThreshold(100)
            .waitDurationInOpenState(Duration.ofMinutes(10))
            .permittedNumberOfCallsInHalfOpenState(1)
            .build();

    private final PendingDeletionRepository pendingDeletions;
    private final StorageService storage;
    private final CircuitBreaker circuitBreaker;

    /** app.storage.cleanup-enabled, lu au démarrage (pas figé à la compilation native comme une condition). */
    private final boolean enabled;

    public StorageCleanupJob(PendingDeletionRepository pendingDeletions, StorageService storage,
                             @Value("${app.storage.cleanup-enabled:true}") boolean enabled) {
        this.pendingDeletions = pendingDeletions;
        this.storage = storage;
        this.enabled = enabled;
        this.circuitBreaker = CircuitBreaker.of("storage-cleanup", STORAGE_CIRCUIT);
        this.circuitBreaker.getEventPublisher().onStateTransition(event -> {
            switch (event.getStateTransition().getToState()) {
                case OPEN -> log.warn("Stockage indisponible : nettoyage suspendu, nouvel essai dans {} min",
                        STORAGE_CIRCUIT.getWaitIntervalFunctionInOpenState().apply(1) / 60_000);
                case CLOSED -> log.info("Stockage de nouveau disponible : nettoyage repris");
                default -> {
                    // Demi-ouverture : rien à signaler, le prochain appel décide.
                }
            }
        });
    }

    /** Premier passage après un intervalle, pas au démarrage de l'application. */
    @Scheduled(fixedDelayString = "${app.storage.cleanup-interval}",
            initialDelayString = "${app.storage.cleanup-interval}")
    public void run() {
        if (this.enabled) {
            drainQueue();
        }
    }

    /**
     * Vide la file par lots, sans tenir compte de app.storage.cleanup-enabled : la purge quotidienne
     * l'appelle juste après avoir mis des clés en file. S'arrête dès que le circuit est ouvert.
     *
     * @return le nombre d'objets supprimés du stockage
     */
    public int drainQueue() {
        int total = 0;
        int removed;
        do {
            removed = pendingDeletions.removeProcessed(this::deleteFromStorage, BATCH_SIZE);
            total += removed;
            if (removed > 0) {
                log.info("{} objet(s) supprimé(s) du stockage", removed);
            }
        } while (removed == BATCH_SIZE && this.circuitBreaker.getState() != CircuitBreaker.State.OPEN);
        return total;
    }

    /**
     * Un objet déjà absent de S3 compte comme supprimé (S3 répond 204). Circuit ouvert : la clé n'est
     * pas tentée et reste en file telle quelle.
     */
    private Outcome deleteFromStorage(PendingDeletion pending) {
        if (!this.circuitBreaker.tryAcquirePermission()) {
            return Outcome.NOT_TRIED;
        }
        final long start = System.nanoTime();
        try {
            storage.deleteFile(pending.storageKey());
            this.circuitBreaker.onSuccess(System.nanoTime() - start, TimeUnit.NANOSECONDS);
            return Outcome.DELETED;
        } catch (RuntimeException e) {
            this.circuitBreaker.onError(System.nanoTime() - start, TimeUnit.NANOSECONDS, e);
            // Ni la clé ni le message ne sont journalisés : seul le type de l'erreur.
            final int attempts = pending.attempts() + 1;
            if (attempts >= REPORTED_ATTEMPTS) {
                log.warn("Suppression d'un objet du stockage en échec après {} essais ({}), à vérifier",
                        attempts, e.getClass().getSimpleName());
            } else {
                log.debug("Suppression d'un objet du stockage impossible ({}), nouvel essai plus tard",
                        e.getClass().getSimpleName());
            }
            return Outcome.FAILED;
        }
    }

    /** Pour les tests : l'état du circuit. */
    CircuitBreaker circuitBreaker() {
        return this.circuitBreaker;
    }

}
