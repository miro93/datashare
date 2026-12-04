package io.github.miro93.datashare.service;

import io.github.miro93.datashare.dto.FileSummary;
import io.github.miro93.datashare.entity.FileData;
import io.github.miro93.datashare.entity.UserAccount;
import io.github.miro93.datashare.exception.MyFilesExceptions;
import io.github.miro93.datashare.properties.AppUploadProperties;
import io.github.miro93.datashare.repository.FileDataRepository;
import io.github.miro93.datashare.repository.PendingDeletionRepository;
import io.github.miro93.datashare.repository.TagRepository;
import io.github.miro93.datashare.repository.UserAccountRepository;
import io.github.miro93.datashare.util.TagLabels;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Espace personnel : les fichiers déposés par l'utilisateur connecté.
 */
@Slf4j
@Service
public class MyFilesService {

    private static final String ACTIVE = "active";

    private static final String EXPIRED = "expired";

    private static final String ALL = "all";

    private final FileDataRepository files;

    private final UserAccountRepository users;

    private final AppUploadProperties uploadProperties;

    private final StorageService storage;

    private final PendingDeletionRepository pendingDeletions;

    private final TagRepository tags;

    private final TagService tagService;

    private final TransactionTemplate transaction;

    private final Clock clock;

    @Autowired
    public MyFilesService(FileDataRepository files, UserAccountRepository users,
                          AppUploadProperties uploadProperties, StorageService storage,
                          PendingDeletionRepository pendingDeletions, TagRepository tags,
                          TagService tagService, TransactionTemplate transaction) {
        this(files, users, uploadProperties, storage, pendingDeletions, tags, tagService, transaction,
                Clock.systemUTC());
    }

    MyFilesService(FileDataRepository files, UserAccountRepository users,
                   AppUploadProperties uploadProperties, StorageService storage,
                   PendingDeletionRepository pendingDeletions, TagRepository tags,
                   TagService tagService, TransactionTemplate transaction, Clock clock) {
        this.files = files;
        this.users = users;
        this.uploadProperties = uploadProperties;
        this.storage = storage;
        this.pendingDeletions = pendingDeletions;
        this.tags = tags;
        this.tagService = tagService;
        this.transaction = transaction;
        this.clock = clock;
    }

    /**
     * @param keycloakId identité du JWT validé
     * @param status     all, active ou expired ; actif par défaut quand il est absent
     * @param tag        ne garde que les fichiers portant ce tag (sans tenir compte de la casse) ;
     *                   absent ou vide : pas de filtre
     * @return les fichiers de l'utilisateur, du plus récent au plus ancien ; liste vide pour un
     * utilisateur encore inconnu (la consultation ne crée pas de compte)
     */
    public List<FileSummary> list(UUID keycloakId, String status, String tag) {
        String filter = status == null ? ACTIVE : status;
        if (!List.of(ALL, ACTIVE, EXPIRED).contains(filter)) {
            throw new MyFilesExceptions.InvalidStatus();
        }
        Instant now = this.clock.instant();
        // Petit volume par utilisateur : le filtre se fait ici, la requête suit l'index de l'historique.
        List<FileData> owned = this.users.findByKeycloakId(keycloakId)
                .map(user -> this.files.findByOwnerIdOrderBySentDateDescIdDesc(user.id()))
                .orElse(List.of())
                .stream()
                .filter(file -> ALL.equals(filter) || filter.equals(statusOf(file, now)))
                .toList();
        if (owned.isEmpty()) {
            return List.of();
        }
        // Une seule requête pour tous les tags de la liste.
        Map<Long, List<String>> labels = this.tags.labelsByFile(owned.stream().map(FileData::getId).toList());
        String wanted = tag == null || tag.isEmpty() ? null : tag.toLowerCase(Locale.ROOT);
        return owned.stream()
                .filter(file -> wanted == null || labels.getOrDefault(file.getId(), List.of()).stream()
                        .anyMatch(label -> label.toLowerCase(Locale.ROOT).equals(wanted)))
                .map(file -> summaryOf(file, now, labels.getOrDefault(file.getId(), List.of())))
                .toList();
    }

    /**
     * @return les tags de l'utilisateur, triés sans tenir compte de la casse ; liste vide pour un
     * utilisateur encore inconnu (aucun compte n'est créé)
     */
    public List<String> tags(UUID keycloakId) {
        return this.users.findByKeycloakId(keycloakId)
                .map(user -> this.tags.labelsOf(user.id()))
                .orElse(List.of());
    }

    /**
     * Remplace les tags d'un fichier de l'utilisateur, expiré ou non. Un fichier d'un autre, anonyme ou
     * inexistant est inconnu (404), même si les tags sont invalides : la propriété est vérifiée avant
     * les tags. Volontairement non transactionnel : la transaction (avec un nouvel essai) est ouverte
     * par {@link TagService#inTransactionWithRetry}. La ligne du fichier y est d'abord verrouillée : une
     * suppression concurrente attend la fin de l'opération, ou a déjà eu lieu (404).
     *
     * @param rawTags tags bruts de la requête ; nul, traité comme une liste vide
     * @return le fichier avec ses tags à jour
     */
    public FileSummary replaceTags(UUID keycloakId, String token, List<String> rawTags) {
        UserAccount user = this.users.findByKeycloakId(keycloakId).orElseThrow(MyFilesExceptions.UnknownFile::new);
        FileData file = this.files.findByToken(token)
                .filter(found -> Objects.equals(found.getOwnerId(), user.id()))
                .orElseThrow(MyFilesExceptions.UnknownFile::new);
        List<String> clean = TagLabels.clean(rawTags == null ? List.of() : rawTags);

        List<String> labels = this.tagService.inTransactionWithRetry(() -> {
            this.files.lockById(file.getId()).orElseThrow(MyFilesExceptions.UnknownFile::new);
            this.tagService.applyTags(user.id(), file.getId(), clean);
            return this.tags.labelsByFile(List.of(file.getId())).getOrDefault(file.getId(), List.of());
        });
        return summaryOf(file, this.clock.instant(), labels);
    }

    /**
     * Supprime un fichier de l'utilisateur. Un fichier d'un autre, anonyme ou inexistant est
     * inconnu (404) : on ne révèle pas son existence. La ligne est supprimée en transaction, en une
     * seule instruction conditionnée au propriétaire ; le trigger met la clé S3 de côté, puis l'objet
     * est supprimé après validation. Un échec du stockage est journalisé sans être remonté : la clé
     * reste en file pour la purge.
     */
    public void delete(UUID keycloakId, String token) {
        UserAccount user = this.users.findByKeycloakId(keycloakId).orElseThrow(MyFilesExceptions.UnknownFile::new);
        Optional<FileData> deleted = this.transaction.execute(status -> this.files.deleteOwnedFile(token, user.id()));
        FileData file = Objects.requireNonNull(deleted).orElseThrow(MyFilesExceptions.UnknownFile::new);

        // Contenu déjà purgé : le trigger n'a rien mis de côté, il n'y a rien à supprimer dans S3.
        if (file.getPurgeDataDate() == null) {
            deleteStoredObject(file.getStorageKey());
        }
    }

    /** Ni la clé ni le message ne sont journalisés : seul le type de l'erreur. */
    private void deleteStoredObject(String storageKey) {
        try {
            this.storage.deleteFile(storageKey);
        } catch (RuntimeException e) {
            log.warn("Objet conservé en file de suppression, échec côté stockage ({})", e.getClass().getSimpleName());
            return;
        }
        try {
            this.pendingDeletions.remove(storageKey);
        } catch (RuntimeException e) {
            log.warn("Clé laissée en file de suppression, échec du retrait ({})", e.getClass().getSimpleName());
        }
    }

    /** Un lien dont la date d'expiration est atteinte est expiré. */
    private static String statusOf(FileData file, Instant now) {
        return file.getExpirationDate().isAfter(now) ? ACTIVE : EXPIRED;
    }

    private FileSummary summaryOf(FileData file, Instant now, List<String> tags) {
        String status = statusOf(file, now);
        String downloadUrl = ACTIVE.equals(status)
                ? this.uploadProperties.downloadBaseUrl() + "/" + file.getToken()
                : null;
        return new FileSummary(file.getToken(), file.getOriginalName(), file.getSizeInBytes(), file.getSentDate(),
                file.getExpirationDate(), status, file.getPasswordHash() != null, tags, downloadUrl);
    }

}
