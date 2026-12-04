package io.github.miro93.datashare.service;

import io.github.miro93.datashare.repository.PendingDeletionRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Supprime du stockage S3 les objets mis de côté dans la file objet_a_supprimer
 * (suppression en cascade d'un fichier ou d'un compte, ou suppression ayant échoué).
 */
@Component
@Slf4j
public class StorageCleanupJob {

    static final int BATCH_SIZE = 100;

    private final PendingDeletionRepository pendingDeletions;
    private final StorageService storage;

    /** app.storage.cleanup-enabled, lu au démarrage (pas figé à la compilation native comme une condition). */
    private final boolean enabled;

    public StorageCleanupJob(PendingDeletionRepository pendingDeletions, StorageService storage,
                             @Value("${app.storage.cleanup-enabled:true}") boolean enabled) {
        this.pendingDeletions = pendingDeletions;
        this.storage = storage;
        this.enabled = enabled;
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
     * l'appelle juste après avoir mis des clés en file.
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
        } while (removed == BATCH_SIZE);
        return total;
    }

    /**
     * Un objet déjà absent de S3 compte comme supprimé (S3 répond 204). Un échec laisse la clé
     * dans la file pour le prochain passage.
     */
    private boolean deleteFromStorage(String storageKey) {
        try {
            storage.deleteFile(storageKey);
            return true;
        } catch (RuntimeException e) {
            // Ni la clé ni le message ne sont journalisés : seul le type de l'erreur.
            log.warn("Suppression d'un objet du stockage impossible ({}), nouvel essai au prochain passage",
                    e.getClass().getSimpleName());
            return false;
        }
    }

}
