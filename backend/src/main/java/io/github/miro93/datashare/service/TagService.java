package io.github.miro93.datashare.service;

import io.github.miro93.datashare.repository.TagRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.Assert;

import java.sql.SQLException;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Pose des tags d'un utilisateur sur ses fichiers.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TagService {

    /**
     * SQLState PostgreSQL rejoués : violation de clé étrangère (23503) et interblocage (40P01).
     */
    private static final Set<String> RETRIED_SQL_STATES = Set.of("23503", "40P01");

    private final TagRepository tags;

    private final TransactionTemplate transaction;

    /**
     * Remplace les tags du fichier par ces libellés, dans la transaction de l'appelant. Seuls des tags
     * de {@code ownerId} sont liés : ils sont retrouvés ou créés pour ce même utilisateur.
     *
     * @param ownerId     propriétaire du fichier
     * @param cleanLabels libellés déjà passés par {@link io.github.miro93.datashare.util.TagLabels#clean}
     */
    public void applyTags(long ownerId, long fileId, List<String> cleanLabels) {
        final List<Long> tagIds = cleanLabels.stream()
                .map(label -> this.tags.findOrCreate(ownerId, label))
                .toList();
        this.tags.replaceLinks(fileId, tagIds);
    }

    /**
     * Exécute {@code work} dans une transaction. Le travail est rejoué une fois dans une nouvelle
     * transaction si un tag est supprimé par une autre requête entre sa récupération et la pose du lien
     * (violation de clé étrangère, SQLState 23503), ou si PostgreSQL détecte un interblocage avec le
     * trigger de nettoyage des tags (40P01) : les tags sont verrouillés dans l'ordre de saisie par
     * l'application, mais par identifiant dans le trigger. PostgreSQL annule la transaction fautive, on
     * ne peut pas rejouer dedans. Les autres erreurs ne sont pas rejouées.
     * <p>
     * Le verrou pris par le trigger sur les tags orphelins (V6) et celui pris sur le fichier par
     * {@link MyFilesService#replaceTags} rendent ce cas très improbable : le nouvel essai n'est qu'un
     * filet de sécurité.
     *
     * @param work doit pouvoir être exécuté deux fois
     * @throws IllegalStateException si une transaction est déjà ouverte : les deux essais rejoindraient la même
     */
    public <T> T inTransactionWithRetry(Supplier<T> work) {
        Assert.state(!TransactionSynchronizationManager.isActualTransactionActive(),
                "inTransactionWithRetry doit être appelé hors de toute transaction");
        try {
            return this.transaction.execute(status -> work.get());
        } catch (DataAccessException e) {
            if (!isRetried(e)) {
                throw e;
            }
            log.info("Conflit avec une opération concurrente sur les tags, nouvel essai ({})",
                    e.getClass().getSimpleName());
            return this.transaction.execute(status -> work.get());
        }
    }

    /** Cherche le SQLState dans les causes : Spring enveloppe l'exception JDBC d'origine. */
    private static boolean isRetried(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && RETRIED_SQL_STATES.contains(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }

}
