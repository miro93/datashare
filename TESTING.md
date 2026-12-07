# Plan de tests

## Niveaux de tests

| Niveau | Outil | Ce qui est vérifié | Emplacement |
|---|---|---|---|
| Unitaire back-end | JUnit 5, Mockito | Une classe isolée, sans contexte Spring ni Docker | `backend/src/test`, classes `*UnitTests` |
| Intégration back-end | Spring Boot Test, Testcontainers | L'API complète contre un vrai PostgreSQL : sécurité, base, migrations | `backend/src/test`, classes marquées `@Tag("integration")` |
| Unitaire front-end | Vitest, Vue Test Utils | Composants et module d'authentification, dépendances simulées | `frontend/tests/unit` |
| Bout en bout | Playwright (ordinateur et mobile) | Parcours réels dans un navigateur, à travers Traefik, Keycloak et l'API | `frontend/tests/e2e` |

Il n'y a pas de suite de tests d'acceptation séparée : les scénarios de bout en bout sont
nommés par user story et vérifient leurs critères d'acceptation. Un critère invisible dans le
navigateur (hachage, propriétaire en base) renvoie à son test d'intégration back-end.

## Critères d'acceptation couverts

| User story | Critère | Scénario |
|---|---|---|
| US01 | Un fichier déposé donne un lien qui permet de le télécharger, avec la durée choisie | `un visiteur dépose un fichier puis le télécharge par le lien obtenu` |
| US01 | Après un dépôt, le logo ramène à l'accueil pour déposer un autre fichier | `après un dépôt, le logo ramène à l'accueil pour un nouveau fichier` |
| US01 | La taille est limitée à 1 Go, vérifiée avant l'envoi | `un fichier de plus de 1 Go est bloqué avant l'envoi` |
| US01 | Un fichier infecté est refusé et l'utilisateur en est informé | `un fichier infecté est refusé par l'antivirus` |
| US02 | Les métadonnées sont visibles avant le téléchargement, puis le fichier est téléchargé | `un destinataire voit les métadonnées puis télécharge le fichier` |
| US02 | Le mot de passe est exigé si le fichier est protégé | `un fichier protégé exige son mot de passe` |
| US02 | Un lien invalide renvoie une erreur explicite | `un lien inconnu affiche une erreur explicite` |
| US03 | Un visiteur crée un compte et arrive connecté | `un visiteur crée son compte et arrive connecté sur DataShare` |
| US03 | Mot de passe conforme à la politique | `un mot de passe trop faible est refusé`, `un mot de passe très courant est refusé` |
| US03 | Les deux saisies du mot de passe sont identiques | `deux mots de passe différents sont refusés` |
| US03 | Email unique | `un email déjà utilisé est refusé` |
| US04 | Connexion par email et mot de passe | `un utilisateur se déconnecte puis se reconnecte avec ses identifiants` |
| US04 | Le JWT authentifie les requêtes vers l'API | même scénario (profil lu sur `GET /api/v1/me`), `l'API refuse une requête sans jeton` |
| US04 | Identifiants incorrects refusés | `un mauvais mot de passe est refusé avec un message` |
| US04 | La session survit au rechargement | `la session est retrouvée après un rechargement de la page` |
| US05 | Les fichiers déposés par l'utilisateur sont listés avec leur échéance, et s'ouvrent depuis la liste | `un utilisateur retrouve son dépôt dans Mon espace, l’ouvre puis le supprime` |
| US05 | Un fichier supprimé disparaît de la liste et son lien ne fonctionne plus | même scénario (suppression par le bouton sur ordinateur, par le menu « ⋮ » sur mobile) |
| US05 | La suppression demande une confirmation | `annuler la confirmation garde le fichier` |
| US05 | Mon espace est réservé aux utilisateurs connectés | `un visiteur qui ouvre /mon-espace se connecte puis y revient` |
| US06 | La suppression efface le fichier stocké et ses métadonnées, sans retour possible | `un utilisateur retrouve son dépôt dans Mon espace, l’ouvre puis le supprime` (le lien ne fonctionne plus) ; intégration : `theOwnerDeletesHisFile` |
| US06 | Seuls les fichiers non expirés sont affichés par défaut | même scénario (onglet « Actifs » ouvert d'emblée) ; intégration : `aUserSeesOnlyHisActiveFilesNewestFirst` |
| US06 | La suppression demande une confirmation côté front | `annuler la confirmation garde le fichier` |
| US06 | Un utilisateur ne supprime que ses propres fichiers | intégration : `anotherUserCannotDeleteIt`, `anAnonymousFileCannotBeDeleted` |
| US07 | Un visiteur non connecté dépose un fichier et obtient un lien | `un visiteur dépose un fichier puis le télécharge par le lien obtenu` |
| US07 | Le fichier anonyme n'est lié à aucun utilisateur | intégration : `anAnonymousUploadReturnsTheDownloadLink` |
| US08 | Un utilisateur connecté ajoute des tags à son dépôt, les retrouve dans Mon espace et filtre la liste par tag | `un utilisateur dépose un fichier avec des tags puis filtre Mon espace par tag` (filtre par une pastille puis par la liste « Tous les tags ») |
| US08 | Les tags d'un fichier se modifient depuis Mon espace ; un tag qui n'est plus porté disparaît du filtre | `un utilisateur modifie les tags d’un fichier et le tag retiré disparaît du filtre` (bouton « Tags » sur ordinateur, menu « ⋮ » sur mobile) |
| US08 | Les tags sont réservés aux utilisateurs connectés | `un visiteur ne voit pas le champ des tags au dépôt` ; intégration : `FileControllerTests.anAnonymousUploadWithTagsIsRefused` |
| US08 | Un tag est unique par utilisateur sans tenir compte de la casse ; la première écriture est gardée | intégration : `TagRepositoryTests.sameLabelInAnotherCaseReusesTheFirstSpelling`, `TagRepositoryTests.twoUsersHaveSeparateTags`, `MyFilesControllerTests.aTagReusedInAnotherCaseKeepsTheFirstSpelling`, `MyFilesControllerTests.theTagFilterIgnoresCase` |
| US08 | Un tag porté par aucun fichier est supprimé | intégration : `TagRepositoryTests.aTagWithoutFilesIsDeleted`, `TagRepositoryTests.deletingTheFileDeletesItsOrphanTags`, `TagRepositoryTests.deletingTheAccountDeletesItsTags` |
| US08 | Un tag fait au plus 30 caractères et ne contient pas de virgule ; un fichier porte au plus 20 tags | unitaires : `TagLabelsUnitTests.countsCodePointsNotUtf16Units`, `TagLabelsUnitTests.refusesACommaInALabel`, `TagLabelsUnitTests.refusesMoreThanTwentyTags` ; intégration : `FileControllerTests.aSingleValueWithACommaIsRefused`, `MyFilesControllerTests.invalidTagsAreRefused` |
| US09 | Le mot de passe est exigé au téléchargement | `un fichier protégé exige son mot de passe` |
| US09 | Le mot de passe est stocké haché | intégration : `passwordAndLifetimeAreApplied` |
| US09 | Minimum 6 caractères | intégration : `aPasswordUnderSixCharactersIsAValidationError` |
| US10 | Une tâche planifiée purge chaque jour les fichiers expirés | intégration : `ExpiredFilePurgeJobTests.purgeRemovesExpiredContentEndToEnd` ; unitaires : `ExpiredFilePurgeJobUnitTests.purgesEveryBatchUntilFewerThanTheBatchSize` |
| US10 | À l'expiration, le fichier et ses données sont supprimés ; un fichier d'utilisateur reste dans son historique sans contenu | intégration : `ExpiredFileRepositoryTests.anExpiredAnonymousFileIsDeletedAndItsKeyQueued`, `ExpiredFileRepositoryTests.anExpiredOwnedFileIsMarkedAndItsKeyQueued` |
| US10 | Un fichier non expiré n'est jamais purgé ; un échec du stockage est retenté | intégration : `ExpiredFileRepositoryTests.aFileNotYetExpiredIsUntouched`, `ExpiredFilePurgeJobTests.aStorageFailureKeepsTheKeyQueued` |
| US10 | Durée de 1 à 7 jours, 7 par défaut, validée côté serveur | `un visiteur dépose un fichier puis le télécharge par le lien obtenu` ; intégration : `FileControllerTests.passwordAndLifetimeAreApplied`, `FileControllerTests.theLifetimeIsLimitedToSevenDays` ; unitaire : `UploadFileServiceUnitTests.anAnonymousUploadIsStoredWithTheDefaults` |

Un test est accepté s'il passe en local et en CI ; une pull request n'est fusionnée que si
tous les niveaux sont verts.

## Exécution

```bash
# Back-end : tests unitaires, tests d'intégration et rapports de couverture (Docker requis)
cd backend && ./gradlew build
./gradlew test                # unitaires seuls
./gradlew integrationTest     # intégration seule

# Front-end : tests unitaires avec couverture
cd frontend && bun run test:unit:coverage

# Bout en bout : environnement Docker et API démarrés (voir README)
cd frontend && bun run test:e2e
```

### Bout en bout avec couverture

```bash
# 1. Démarrer l'API avec l'agent JaCoCo (depuis la racine du dépôt)
cd backend && ./gradlew bootJar && AGENT="$(./gradlew -q jacocoAgentPath | tail -1)" && cd ..
set -a && . ./.env && set +a
java "-javaagent:$AGENT=destfile=backend/build/jacoco/e2e.exec" -jar backend/build/libs/datashare-0.0.1-SNAPSHOT.jar

# 2. Dans un autre terminal : scénarios avec le front instrumenté (aucun serveur Vite déjà lancé)
cd frontend && bun run test:e2e:coverage

# 3. Arrêter l'API (Ctrl+C) puis produire le rapport du back-end
cd backend && ./gradlew jacocoE2eReport
```

## Rapports de couverture

| Rapport | Emplacement après exécution |
|---|---|
| Back-end, tests unitaires | `backend/build/reports/jacoco/unit/html/index.html` |
| Back-end, tests d'intégration | `backend/build/reports/jacoco/integration/html/index.html` |
| Back-end, unitaires + intégration | `backend/build/reports/jacoco/all/html/index.html` |
| Back-end, bout en bout | `backend/build/reports/jacoco/e2e/html/index.html` |
| Front-end, tests unitaires | `frontend/coverage/unit/index.html` |
| Front-end, bout en bout | `frontend/coverage/e2e/index.html` |
| Scénarios Playwright | `frontend/playwright-report/index.html` |

En CI, ces rapports sont joints à chaque exécution (artefacts) et une synthèse apparaît dans
le résumé du job. `python3 scripts/coverage_summary.py` produit la même synthèse en local.

## Seuil de couverture

Objectif indicatif : **70 % des lignes**. Il est mesuré et affiché, sans faire échouer la CI.

Mesures du 7 décembre 2026 (US01 à US10 livrées) :

| Rapport | Lignes couvertes | Couverture | Objectif 70 % |
|---|---|---|---|
| Back-end — tests unitaires | 417 / 574 | 72.6 % | atteint |
| Back-end — tests d'intégration | 495 / 574 | 86.2 % | atteint |
| Back-end — unitaires + intégration | 556 / 574 | 96.9 % | atteint |
| Back-end — bout en bout | 401 / 574 | 69.9 % | non atteint, de peu |
| Front-end — tests unitaires | 564 / 580 | 97.2 % | atteint |
| Front-end — bout en bout | 182 / 218 | 83.5 % | atteint |

Les tests : 145 unitaires et 91 d'intégration pour le back-end, 223 unitaires pour le front,
45 scénarios de bout en bout (un scénario propre au mobile est ignoré sur ordinateur). Tous
passent.

Lecture de la ligne sous l'objectif :

- **Back-end, bout en bout** : un navigateur ne déclenche ni la purge nocturne des fichiers
  expirés, ni la plupart des erreurs (antivirus indisponible, stockage en panne, corps de
  requête malformé) : le paquet `exception` n'est couvert qu'à 20 % par ces scénarios. Ces
  chemins sont vérifiés par les tests d'intégration, et le cumul unitaires + intégration
  atteint 96,9 %.

Back-end, tests unitaires et d'intégration cumulés :

![Rapport JaCoCo du back-end](docs/testing/couverture-backend.png)

Front-end, tests unitaires :

![Rapport de couverture des tests unitaires du front-end](docs/testing/couverture-frontend-unitaires.png)

Bout en bout, côté front-end puis côté back-end :

![Rapport de couverture du front-end pendant les scénarios](docs/testing/couverture-frontend-e2e.png)

![Rapport JaCoCo du back-end pendant les scénarios](docs/testing/couverture-backend-e2e.png)
