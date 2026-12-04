package io.github.miro93.datashare.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Active les tâches planifiées. Désactivable avec app.storage.cleanup-enabled=false
 * (la seule tâche planifiée est le nettoyage du stockage).
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "app.storage.cleanup-enabled", havingValue = "true", matchIfMissing = true)
class SchedulingConfig {

}
