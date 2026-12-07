# Maintenance

Ce document décrit comment DataShare est tenu à jour : ce qu'on met à jour, à quelle fréquence,
avec quelle procédure, et les risques à surveiller.

## Ce qui doit être maintenu

| Élément | Version actuelle | Où | Source des mises à jour |
|---|---|---|---|
| Back-end : Spring Boot, bibliothèques | Spring Boot 4.2.0, Java 25 | `backend/build.gradle.kts` | Dependabot (Gradle) |
| Outil de build | Gradle 9.9.3 | `backend/gradle/wrapper` | Notes de version de Gradle |
| Compilation native | GraalVM 25, plugin 1.1.18 | `backend/build.gradle.kts` | Notes de version GraalVM |
| Front : Vue, Ionic, Capacitor, keycloak-js | Vue 3.5, Ionic 9, Capacitor 8 | `frontend/package.json` | Dependabot (Bun) |
| Outils du dépôt : husky, commitlint | — | `package.json` | Dependabot (Bun) |
| Actions GitHub de la CI | — | `.github/workflows` | Dependabot (Actions) |
| Images Docker | Traefik 3.8.0, PostgreSQL 18.7, Keycloak 26.8.2, RustFS 1.0.7, ClamAV 1.5.5, épinglées par digest | `compose.yaml` | Dependabot (docker-compose), scan Trivy, notes de version |
| Signatures antivirus | — | volume `clamav-data` | `freshclam`, intégré à l'image ClamAV |
| Schéma de base | 9 migrations Flyway | `backend/src/main/resources/db/migration` | Évolutions de l'application |
| Realm Keycloak | — | `infra/keycloak/datashare-realm.json` | Évolutions de l'application |

## Fréquence

| Quand | Quoi | Comment |
|---|---|---|
| En continu | Signatures antivirus | `freshclam` dans le conteneur ClamAV, sans intervention |
| En continu | Secrets poussés par erreur | Détection de secrets GitHub, push bloqué |
| À chaque pull request | Compilation, tests, couverture, CodeQL, messages de commit | CI ([TESTING.md](TESTING.md)) |
| Chaque jour, 3 h | Purge des fichiers expirés (US10) | Tâche planifiée de l'API, voir les journaux |
| Chaque lundi | Analyse CodeQL complète | `.github/workflows/codeql.yml` |
| Chaque semaine | Pull requests Dependabot (Gradle, Bun, Actions, digests des images) | Revue puis fusion, procédure ci-dessous |
| Chaque lundi | Scan Trivy des images de `compose.yaml` | Workflow `trivy-images.yml` ; une CRITICAL corrigeable le fait échouer |
| À leur échéance | Exceptions datées du scan (`.trivyignore.yaml`) | Revoir chaque exception avant sa date d'expiration : corriger, ou la reconduire avec justification |
| Chaque mois | Scan de sécurité complet et test de performance | Procédures de [SECURITY.md](SECURITY.md) et [PERF.md](PERF.md) |
| Sans attendre | Vulnérabilité critique exploitable sur une dépendance utilisée | Correctif de sécurité, procédure ci-dessous |

Dependabot attend 7 jours avant de proposer une version qui vient de sortir (`cooldown`) :
on évite ainsi les versions retirées peu après leur publication et les paquets compromis
découverts dans les premiers jours.

## Procédures

### Mettre à jour une dépendance (pull request Dependabot)

1. Lire les notes de version, surtout pour une version majeure : changements cassants,
   dépréciations.
2. Laisser la CI tourner : tests unitaires, d'intégration et de bout en bout, CodeQL.
3. Pour une dépendance du back-end, construire et lancer **l'image native** une fois
   (`./gradlew nativeCompile`, voir le [README](README.md#image-native)) : les tests sur la JVM
   ne détectent pas une réflexion manquante en natif.
4. Pour Capacitor ou un plugin natif, lancer `bunx cap sync` et ouvrir les apps Android et iOS.
5. Fusionner seulement si tout est vert ; une version majeure passe par une revue manuelle.

### Mettre à jour une image Docker

1. Lire les notes de version (Keycloak et PostgreSQL ont des procédures de montée de version
   majeure).
2. Changer le tag et le digest dans `compose.yaml` (`docker buildx imagetools inspect <image>:<tag>`
   donne le digest ; Dependabot le fait pour les mises à jour mineures), puis
   `docker compose pull && docker compose up -d`.
3. Relancer le scan Trivy de l'image et les tests de bout en bout.
4. **PostgreSQL** : une version majeure (18 → 19) change le format des données. Sauvegarder avec
   `pg_dump`, puis restaurer dans la nouvelle version (ou utiliser `pg_upgrade`).
5. **Keycloak** : vérifier que le realm s'importe toujours et que le thème `datashare`
   s'affiche (inscription, connexion).

### Modifier le schéma de base

Toujours par une **nouvelle** migration Flyway `V10__…sql`, jamais en modifiant une migration
déjà appliquée : Flyway refuserait de démarrer (somme de contrôle différente). Les tests
d'intégration rejouent toutes les migrations sur un PostgreSQL neuf (Testcontainers).

### Corriger une vulnérabilité

1. Évaluer l'exposition : la bibliothèque est-elle livrée ou réservée au développement ? Le
   code vulnérable est-il appelé ? Voir les décisions de [SECURITY.md](SECURITY.md).
2. Monter de version ; si aucun correctif n'existe, documenter le risque accepté dans
   SECURITY.md et ouvrir une issue de suivi.
3. Ajouter un test de non-régression quand le défaut est dans notre code (par exemple
   `MalformedMultipartTests`).

### Revenir en arrière

Chaque modification passe par une pull request : `git revert` sur le commit de fusion annule
une mise à jour. Une migration Flyway déjà appliquée ne s'annule pas : on écrit une migration
corrective. Avant toute montée de version de PostgreSQL ou de Keycloak, une sauvegarde de la
base concernée est obligatoire.

## Risques

| Risque | Probabilité | Impact | Mesure |
|---|---|---|---|
| Une mise à jour casse l'image native (réflexion, ressources) | Moyenne | Élevé : l'API ne démarre pas | Construire et lancer l'image native avant de fusionner |
| Version majeure de Spring Boot ou d'Ionic avec changements cassants | Moyenne | Moyen | Notes de version, tests de bout en bout, fusion manuelle |
| Paquet npm compromis (chaîne d'approvisionnement) | Faible | Élevé | Délai de 7 jours de Dependabot, `bun.lock` versionné, revue des PR |
| Vulnérabilité sans correctif dans une image de base | Élevée | Variable | Scan Trivy hebdomadaire en CI, images épinglées par digest, exceptions datées et justifiées |
| Signatures ClamAV périmées (freshclam bloqué) | Faible | Élevé : virus récents non détectés | Surveiller les journaux de `freshclam` |
| Montée de version de PostgreSQL sans sauvegarde | Faible | Critique : perte de données | Sauvegarde obligatoire avant toute montée |
| Purge quotidienne en échec | Faible | Moyen : stockage qui grossit, fichiers expirés conservés | Clé en échec reportée sans bloquer la file, avertissement après 10 essais, circuit breaker si S3 est en panne |
| Dépendance abandonnée par ses mainteneurs | Faible | Moyen | Vérifier l'activité du projet avant d'ajouter une dépendance |

## Dette connue

Les points différés sont suivis en issues GitHub, notamment :

- [#49](https://github.com/miro93/datashare/issues/49) montée de PostgreSQL 18 vers 19 (sauvegarde et restauration) ;
- [#41](https://github.com/miro93/datashare/issues/41) `tar@7` via `@capacitor/cli`.
