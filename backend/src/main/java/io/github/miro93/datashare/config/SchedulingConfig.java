package io.github.miro93.datashare.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Active les tâches planifiées. Toujours actif : une condition sur une propriété serait figée à la
 * compilation native (AOT). Le nettoyage du stockage se désactive lui-même avec
 * app.storage.cleanup-enabled=false (voir StorageCleanupJob).
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
class SchedulingConfig {

}
