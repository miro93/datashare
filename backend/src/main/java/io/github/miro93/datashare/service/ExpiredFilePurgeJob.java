package io.github.miro93.datashare.service;

import io.github.miro93.datashare.repository.ExpiredFileRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Purge quotidienne des fichiers expirés : la ligne d'un dépôt anonyme est supprimée, celle d'un
 * utilisateur reste dans son historique avec son contenu purgé. Les clés de stockage mises en file
 * par les triggers sont ensuite supprimées de S3 sans attendre le prochain passage du nettoyage.
 */
@Component
@Slf4j
public class ExpiredFilePurgeJob {

    static final int BATCH_SIZE = 100;

    private final ExpiredFileRepository expiredFiles;
    private final StorageCleanupJob cleanup;

    /** app.storage.purge-enabled, lu au démarrage (pas figé à la compilation native comme une condition). */
    private final boolean enabled;

    public ExpiredFilePurgeJob(ExpiredFileRepository expiredFiles, StorageCleanupJob cleanup,
                               @Value("${app.storage.purge-enabled:true}") boolean enabled) {
        this.expiredFiles = expiredFiles;
        this.cleanup = cleanup;
        this.enabled = enabled;
    }

    @Scheduled(cron = "${app.storage.purge-cron}", zone = "${app.storage.purge-zone}")
    public void run() {
        if (!this.enabled) {
            return;
        }
        try {
            int total = 0;
            int purged;
            do {
                purged = expiredFiles.purgeBatch(BATCH_SIZE);
                total += purged;
            } while (purged == BATCH_SIZE);
            if (total > 0) {
                log.info("{} fichier(s) expiré(s) purgé(s)", total);
            }
        } finally {
            // Même sans fichier purgé (restes d'un passage précédent), et même si un lot échoue :
            // les clés des lots déjà validés doivent être supprimées de S3.
            cleanup.drainQueue();
        }
    }

}
