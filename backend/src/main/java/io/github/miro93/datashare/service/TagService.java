package io.github.miro93.datashare.service;

import io.github.miro93.datashare.repository.TagRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.function.Supplier;

/**
 * Pose des tags d'un utilisateur sur ses fichiers.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TagService {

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
     * Exécute {@code work} dans une transaction. Si un tag est supprimé par une autre requête entre sa
     * récupération et la pose du lien (violation de clé étrangère), le travail est rejoué une fois dans
     * une nouvelle transaction : PostgreSQL annule la transaction fautive, on ne peut pas rejouer dedans.
     * À appeler hors de toute transaction, sinon les deux essais rejoindraient la même.
     *
     * @param work doit pouvoir être exécuté deux fois
     */
    public <T> T inTransactionWithRetry(Supplier<T> work) {
        try {
            return this.transaction.execute(status -> work.get());
        } catch (DataIntegrityViolationException e) {
            log.info("Tag supprimé pendant l'opération, nouvel essai ({})", e.getClass().getSimpleName());
            return this.transaction.execute(status -> work.get());
        }
    }

}
