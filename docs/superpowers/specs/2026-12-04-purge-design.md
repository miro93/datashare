# Purge planifiée des fichiers expirés (US10)

## Intention

Les fichiers expirent selon la durée choisie au dépôt (déjà fait : le lien est refusé dès
`date_expiration`). Il manque la purge : aujourd'hui le contenu d'un fichier expiré reste
dans MinIO pour toujours, alors que Mon espace affiche « il n'est plus stocké chez nous ».
Sujet : « Une tâche planifiée (cron ou équivalent) purge les fichiers expirés chaque jour.
À l'expiration : suppression du fichier et des données associées. » Issue #23.

## Objectifs

- Une fois par jour, à heure fixe configurable, tout fichier expiré non encore purgé est
  purgé (décision utilisateur, option A).
- Règle déjà fixée dans `docs/mcd.md` :
  - fichier anonyme : contenu et ligne supprimés ;
  - fichier d'un utilisateur : contenu supprimé, `date_purge_contenu` renseignée ; la ligne
    (et ses tags) reste dans Mon espace, onglet « Expiré », jusqu'à sa suppression par
    l'utilisateur.
- Aucun contenu oublié dans MinIO, même si MinIO ou l'API tombe pendant la purge.

## Hors périmètre

- Modifier l'écran Mon espace ou la page de téléchargement (rien ne change côté front).
- Purger les lignes des fichiers d'utilisateurs expirés.

## Anti-objectifs

- Un contenu supprimé de MinIO alors que le fichier n'est pas expiré.
- Une clé de stockage perdue (contenu orphelin pour toujours).

## Approches considérées

- **A. Passer par la file `objet_a_supprimer` (retenue par l'utilisateur).** En base, la
  purge supprime les lignes anonymes (le trigger V3 met la clé en file) et renseigne
  `date_purge_contenu` des autres (un nouveau trigger met la clé en file). Puis elle vide
  la file aussitôt. Un échec MinIO laisse la clé en file pour le nettoyage existant.
- **B. Effacer dans MinIO puis mettre la base à jour, fichier par fichier.** Écartée : une
  panne entre les deux étapes laisse un état incohérent ou un contenu perdu.
- **C. Comme A, sans vider la file tout de suite.** Écartée : jusqu'à 15 minutes de plus.

## Comportement

### Base (migration V7)

- Trigger `AFTER UPDATE OF date_purge_contenu ON fichier`, par ligne, quand
  `OLD.date_purge_contenu IS NULL AND NEW.date_purge_contenu IS NOT NULL` : insère
  `cle_stockage` dans `objet_a_supprimer` (même fonction que V3 ou équivalente).
- Le trigger de suppression V3 ne réagit pas à la suppression d'une ligne déjà purgée
  (`WHEN OLD.date_purge_contenu IS NULL`) : la suppression manuelle d'un fichier purgé ne
  remet rien en file. Rien à changer.

### Tâche planifiée

- `app.storage.purge-cron` (défaut `0 0 3 * * *`, 3 h du matin) et
  `app.storage.purge-zone` (défaut `Europe/Paris`) ; `app.storage.purge-enabled`
  (défaut `true`, lu à l'exécution comme `cleanup-enabled`, désactivé dans les tests).
- Expiré = `date_expiration <= now()` (même règle que Mon espace et le téléchargement).
- Par lots (100), chacun dans sa transaction, avec `FOR UPDATE SKIP LOCKED` (plusieurs
  instances possibles), via l'index `idx_fichier_a_purger` :
  - `DELETE` des fichiers anonymes expirés (`id_utilisateur IS NULL`) ;
  - `UPDATE … SET date_purge_contenu = now()` des fichiers d'utilisateurs expirés.
- Ensuite, vidage de la file avec le code existant du nettoyage (`StorageCleanupJob`).
- Journal : nombres de fichiers purgés et d'objets supprimés, jamais de clé ni de nom.
- Un ticket de téléchargement en cours pour un fichier purgé échoue proprement (le lien
  était déjà refusé à l'expiration).

### Documentation

- `docs/mcd.md` inchangé (la règle y est déjà) ; `application.properties` commenté ;
  `TESTING.md` : lignes US10 ; la PR ferme l'issue #23.

## Tests attendus

Intégration (Testcontainers + MinIO de test ou stockage simulé selon l'existant) :
fichier anonyme expiré → ligne et contenu supprimés ; fichier d'utilisateur expiré →
contenu supprimé, ligne gardée avec `date_purge_contenu`, toujours listé dans « Expiré »
avec ses tags ; fichier non expiré → intact ; MinIO en échec → clé restée en file ;
second passage → rien de plus ; suppression manuelle d'un fichier purgé → rien en file.
Pas de nouveau scénario E2E (une purge quotidienne ne se déclenche pas dans un parcours).

## Choix faits sans décision explicite de l'utilisateur

- Heure 3 h, fuseau Europe/Paris, configurables ; lots de 100 ; interrupteur
  `purge-enabled`.
- Trigger sur la mise à jour de `date_purge_contenu` plutôt qu'une insertion par
  l'application (même mécanique que V3, aucun chemin ne peut l'oublier).
- Pas d'E2E.

## Ce qui reste au choix du développeur

Nom des classes, découpage entre la tâche et le dépôt, texte exact des journaux.
