---
title: "DataShare — Documentation technique"
subtitle: "Prototype de plateforme de transfert sécurisé de fichiers"
author: "Murat Turk"
date: "Décembre 2026"
---

# DataShare — Documentation technique

**Projet :** Pilotez le développement d'une solution informatique · **Auteur :** Murat Turk ·
**Dépôt :** [github.com/miro93/datashare](https://github.com/miro93/datashare) ·
**Version :** décembre 2026

DataShare permet à un freelance ou à une petite entreprise de déposer un fichier et d'obtenir
un lien de téléchargement temporaire, éventuellement protégé par mot de passe. Un utilisateur
connecté retrouve l'historique de ses dépôts, les classe par tags et les supprime ; un visiteur
peut déposer sans compte. Le prototype est disponible sur le web et en apps Android et iOS.

## Sommaire

1. Architecture de l'application
2. Choix technologiques justifiés
3. Modèle de données
4. Documentation d'API
5. Sécurité et gestion des accès
6. Qualité, tests et maintenance
7. Processus d'installation et d'exécution
8. Utilisation de l'IA dans le développement

## 1. Architecture de l'application

### Vue d'ensemble

![Vue d'ensemble : clients, Traefik, front, API, Keycloak](diagrams/architecture-vue-ensemble.svg)

Les clients web et mobiles ne parlent qu'à **Traefik**, en HTTPS. Traefik termine TLS et route
chaque requête selon son chemin : `/api` vers l'API Spring Boot, `/auth` vers Keycloak, le reste
vers le front. Aucun autre service n'est exposé.

### Réseau interne

![Réseau interne : API, ClamAV, PostgreSQL, S3, Keycloak](diagrams/architecture-reseau-interne.svg)

L'API est le seul composant à joindre l'antivirus, la base et le stockage. Keycloak a sa
propre base, sur un réseau Docker isolé que seul Keycloak peut joindre. Chaque schéma porte
sa légende ; leurs sources éditables sont dans `docs/diagrams/`.

### Briques logicielles

| Brique | Technologie | Rôle |
|---|---|---|
| Client web et mobile | Vue 3 + Ionic 9, Capacitor 8 | Interface conforme aux maquettes Figma ; même code empaqueté en apps Android et iOS |
| Reverse proxy | Traefik 3.8 | Point d'entrée unique, HTTPS, routage, limite anti-flood |
| API | Spring Boot 4.2, Java 25, image native GraalVM | Règles métier, contrôle des fichiers, limitation par IP, purge planifiée |
| Authentification | Keycloak 26.8 | Inscription, connexion, mots de passe des comptes, émission des JWT |
| Antivirus | ClamAV 1.5 (clamd) | Analyse de chaque fichier avant stockage |
| Base applicative | PostgreSQL 18 | Métadonnées des fichiers, tags, profils |
| Stockage | S3 (RustFS en développement, AWS S3 visé en production) | Contenu des fichiers et des avatars, chiffré au repos |

### Flux principaux

**Dépôt d'un fichier.** Le front envoie le fichier à `POST /api/v1/files` (multipart). L'API
vérifie la taille (1 Go maximum), l'extension et le type réel du contenu (signature, avec Apache
Tika), puis le fait analyser par ClamAV. Un fichier sain est écrit dans S3 et ses métadonnées
dans PostgreSQL ; l'API renvoie le lien de téléchargement.

![Séquence du dépôt d'un fichier](diagrams/sequence-upload.svg)

**Téléchargement par lien.** Le destinataire consulte les métadonnées du lien, demande un
ticket (en donnant le mot de passe si le fichier est protégé), puis télécharge le contenu avec
ce ticket. Le ticket est à usage unique et valable 5 minutes : le navigateur peut télécharger
par simple navigation, sans exposer le mot de passe dans l'URL.

![Séquence du téléchargement par lien](diagrams/sequence-download.svg)

**Expiration.** Une tâche planifiée de l'API tourne chaque nuit à 3 h. Elle supprime de S3 le
contenu des fichiers expirés, par lots de 100. Une suppression qui échoue est retentée plus
tard, avec une attente croissante, et un circuit breaker suspend le nettoyage si S3 est en panne. Les métadonnées d'un fichier d'utilisateur
restent dans son historique, celles d'un fichier anonyme sont supprimées. Avant même ce
passage, l'API refuse le téléchargement d'un lien expiré (410).

## 2. Choix technologiques justifiés

| Élément | Technologie choisie | Alternatives | Justification |
|---|---|---|---|
| Langage back-end | Java 25 | TypeScript (Node.js), C# | Typage fort et écosystème mûr pour une API sensible (fichiers, sécurité) ; version LTS récente (records, threads virtuels) |
| Framework back-end | Spring Boot 4.2 (Spring MVC, Spring Security, Spring Data JDBC) | Quarkus, Micronaut, NestJS | Spring Security gère nativement un serveur de ressources OAuth2/JWT ; standard du marché, documentation abondante |
| Exécution | Image native GraalVM | JVM classique | Démarrage en 0,2 s et mémoire divisée par trois environ (voir [PERF.md](../PERF.md)) : adapté à un hébergement facturé à la ressource |
| Accès aux données | Spring Data JDBC, `JdbcClient`, Flyway | JPA/Hibernate | SQL explicite et prévisible, moins de réflexion (plus simple en natif) ; migrations versionnées |
| Front-end | Vue 3 + Ionic 9, TypeScript | React, Angular, Flutter ; JavaScript | Un seul code pour le web, Android et iOS, composants mobiles prêts à l'emploi ; erreurs détectées à la compilation (`vue-tsc`) |
| Apps natives | Capacitor 8 | React Native, apps natives séparées | Empaquette le même front web ; accès au stockage chiffré et aux liens profonds |
| Base de données | PostgreSQL 18 (SQL) | MySQL, MongoDB (NoSQL) | Données relationnelles (utilisateurs, fichiers, tags) avec contraintes d'intégrité ; index partiels et triggers utilisés par la purge et les tags |
| Stockage des fichiers | S3 : RustFS en développement, AWS S3 en production | Système de fichiers local, MinIO | Le contenu ne charge pas la base ; même API S3 en local et en production ; chiffrement au repos |
| Authentification | Keycloak (OpenID Connect, PKCE) | Spring Security seul, Auth0 | Mots de passe, politique, anti-force brute et sessions gérés par un produit éprouvé, auto-hébergé et gratuit |
| Antivirus | ClamAV | API d'analyse en ligne | Open source, local : les fichiers ne quittent pas l'infrastructure |
| Reverse proxy | Traefik | Nginx, Caddy | Configuration déclarative, HTTPS, en-têtes et limite de débit intégrés |
| Limitation de débit | Bucket4j + Caffeine | Traefik seul, Redis | Règles fines par IP dans l'API, sans service supplémentaire pour une seule instance |
| Résilience | Resilience4j (circuit breaker) | Boucle de réessai maison, Spring Retry | Suspend le nettoyage du stockage quand S3 est en panne ; module cœur seul, sans AOP, compatible avec l'image native |
| Conteneurs | Docker Compose | Kubernetes | Suffisant pour un prototype et une démonstration ; une seule commande pour tout démarrer |
| CI/CD | GitHub Actions, CodeQL, Dependabot, Trivy | GitLab CI, Jenkins | Intégré au dépôt GitHub, gratuit pour un dépôt public ; images scannées chaque semaine |
| Tests | JUnit 5, Mockito, Testcontainers, Vitest, Playwright | H2 en mémoire, Cypress | Tests d'intégration sur un vrai PostgreSQL ; Playwright couvre ordinateur et mobile |
| Outils de développement | Git, IntelliJ IDEA, Gradle (Kotlin DSL), Bun, ESLint, Prettier, husky + commitlint | Maven, npm | Builds reproductibles ; style et messages de commit vérifiés automatiquement |

## 3. Modèle de données

### Modèle conceptuel (Merise)

![MCD : UTILISATEUR, FICHIER, TAG](diagrams/mcd.svg)

| Association | Entité | Cardinalité | Lecture |
|---|---|---|---|
| DÉPOSE | UTILISATEUR | 0,n | Un utilisateur dépose aucun, un ou plusieurs fichiers |
| DÉPOSE | FICHIER | 0,1 | Un fichier a un propriétaire, ou aucun s'il est déposé anonymement |
| POSSÈDE | UTILISATEUR | 0,n | Un utilisateur possède aucun, un ou plusieurs tags |
| POSSÈDE | TAG | 1,1 | Un tag appartient à un seul utilisateur |
| PORTE | FICHIER | 0,n | Un fichier porte aucun, un ou plusieurs tags |
| PORTE | TAG | 1,n | Un tag est porté par au moins un fichier |

### Modèle physique (PostgreSQL)

Le schéma est créé par 9 migrations Flyway (`backend/src/main/resources/db/migration`).

| Table | Colonnes principales | Contraintes et index |
|---|---|---|
| `utilisateur` | `id_utilisateur`, `id_keycloak`, `cle_avatar`, `date_creation` | `id_keycloak` unique (lien avec le compte Keycloak) |
| `fichier` | `id_fichier`, `jeton`, `nom_original`, `type_mime`, `taille_octets`, `cle_stockage`, `hash_mot_de_passe`, `date_envoi`, `date_expiration`, `date_purge_contenu`, `id_utilisateur` | `jeton` unique ; `id_utilisateur` facultatif (dépôt anonyme), supprimé en cascade avec le compte ; index partiel des fichiers à purger |
| `tag` | `id_tag`, `id_utilisateur`, `libelle` | Libellé unique par utilisateur sans tenir compte de la casse (index sur `lower(libelle)`) |
| `fichier_tag` | `id_fichier`, `id_tag` | Clé primaire composée ; un trigger supprime les tags qui ne sont plus portés |
| `objet_a_supprimer` | `id_objet`, `cle_stockage`, `date_demande`, `tentatives`, `prochain_essai` | File des objets S3 à effacer, alimentée par trigger et vidée par l'API ; une clé en échec est reportée (index sur `prochain_essai`) |

### Règles de gestion

- Les identifiants numériques restent internes ; seul le `jeton` aléatoire du lien est public.
- L'état d'un lien n'est pas stocké : il est actif tant que `date_expiration` est dans le futur.
- Un fichier anonyme ne porte pas de tags ; un fichier ne porte que les tags de son propriétaire.
- Seul le hash du mot de passe d'un fichier est stocké.
- Les comptes (email, nom, mot de passe) sont dans la base de Keycloak ; le contenu des
  fichiers et des avatars est dans S3 ; les tickets et les compteurs de limitation sont en
  mémoire dans l'API.

Le détail des règles est dans [docs/mcd.md](mcd.md).

## 4. Documentation d'API

Le contrat entre le front et l'API est une spécification **OpenAPI 3.1** :
[`docs/openapi.yaml`](openapi.yaml), lisible dans n'importe quel éditeur OpenAPI (Swagger
Editor, IntelliJ, Postman). Toutes les routes sont préfixées par `/api/v1`. Les erreurs
suivent la RFC 9457 (`application/problem+json`), avec la liste des champs invalides pour les
erreurs de validation.

| Méthode | Route | Rôle | Accès |
|---|---|---|---|
| POST | `/files` | Déposer un fichier (options : mot de passe, durée de 1 à 7 jours, tags) | Public ou JWT |
| GET | `/files` | Historique de ses fichiers, filtrable par état et par tag | JWT |
| DELETE | `/files/{token}` | Supprimer un de ses fichiers | JWT, propriétaire |
| PUT | `/files/{token}/tags` | Remplacer les tags d'un fichier | JWT, propriétaire |
| GET | `/downloads/{token}` | Métadonnées d'un lien (nom, taille, échéance, protection) | Public |
| POST | `/downloads/{token}/tickets` | Obtenir un ticket de téléchargement (vérifie le mot de passe) | Public |
| GET | `/downloads/{token}/content` | Télécharger le contenu en échange d'un ticket | Public |
| GET | `/tags` | Lister ses tags | JWT |
| GET | `/me` | Profil (créé en base à la première requête) | JWT |
| GET, PUT, DELETE | `/me/avatar` | Lire, définir ou retirer son avatar | JWT |

Le respect du contrat est vérifié par les tests d'intégration des contrôleurs, et le scan ZAP
de l'API a été lancé directement à partir de ce fichier ([SECURITY.md](../SECURITY.md)).

## 5. Sécurité et gestion des accès

**Authentification.** OpenID Connect avec Keycloak, flux *authorization code* avec PKCE : les
mots de passe ne transitent jamais par le front ni par l'API. Le front envoie ensuite le JWT
dans l'en-tête `Authorization: Bearer`. L'API vérifie la signature (clés publiques de Keycloak),
l'expiration, l'émetteur, l'audience `datashare-api` et le sujet (un UUID Keycloak, sinon 401). Le jeton d'accès vit 5 minutes et le
jeton de renouvellement change à chaque usage. Dans les apps mobiles, les jetons sont dans le
stockage chiffré de l'appareil.

**Gestion des accès.** Il n'y a pas de rôles : l'application distingue le visiteur anonyme et
l'utilisateur connecté. L'API est fermée par défaut ; seules quatre routes sont publiques (dépôt
et téléchargement). Un utilisateur n'agit que sur ses propres fichiers et tags : le propriétaire
est vérifié à chaque requête. Sur un lien, le jeton aléatoire de 128 bits tient lieu de droit
d'accès.

**Mesures de sécurisation.**

- HTTPS forcé par Traefik, HSTS, TLS 1.2 minimum ; aucun service interne exposé.
- Mots de passe des comptes hachés par Keycloak : 8 caractères minimum avec majuscule,
  minuscule, chiffre et caractère spécial, différent de l'email, absent de la liste des
  100 000 mots de passe les plus compromis (NCSC) ; blocage temporaire après 5 échecs.
- Mots de passe des fichiers hachés par l'API, jamais restitués.
- Validation des entrées côté serveur (Bean Validation), requêtes SQL paramétrées.
- En-têtes de sécurité : CSP `default-src 'none'`, `X-Frame-Options: DENY`,
  `Referrer-Policy: no-referrer`, `Cross-Origin-Resource-Policy: same-origin`, `nosniff`.
- Liens privés tenus hors des moteurs de recherche : `noindex` sur la page de téléchargement et
  `X-Robots-Tag: noindex` sur l'API.
- CORS limité aux origines du front et des apps ; erreurs sans détail interne.
- Chiffrement au repos du bucket S3 ; console d'administration Keycloak jamais routée.

**Limites et protections.**

| Protection | Valeur |
|---|---|
| Taille maximale d'un fichier | 1 Go, vérifiée dans le front avant l'envoi puis par l'API |
| Types refusés | Exécutables (Windows, Linux, macOS), scripts, installeurs, archives Java, par type réel |
| Antivirus | Fichier infecté refusé ; ClamAV indisponible = dépôt refusé |
| Durée de vie d'un lien | 1 à 7 jours (7 par défaut), contrôlée par l'API |
| Mot de passe d'un fichier | 6 caractères minimum ; 5 essais par IP et par fichier sur 15 minutes |
| Limite de débit | Traefik : 100 req/s par IP ; API : 120 req/min par IP, réponse 429 avec `Retry-After` |

## 6. Qualité, tests et maintenance

Le plan de suivi de la qualité tient en quatre fichiers à la racine du dépôt.

**[TESTING.md](../TESTING.md) : plan de tests.** Quatre niveaux : tests unitaires et
d'intégration du back-end (JUnit, Testcontainers avec un vrai PostgreSQL), tests unitaires du
front (Vitest) et tests de bout en bout (Playwright, sur ordinateur et sur mobile, à travers
Traefik, Keycloak et l'API). Chaque critère d'acceptation des user stories US01 à US10 est relié
à un scénario.

| Couverture des lignes (7 décembre 2026) | Back-end | Front-end |
|---|---|---|
| Tests unitaires | 72,6 % | 97,2 % |
| Unitaires + intégration | 97,0 % | — |
| Bout en bout | 67,6 % | 86,1 % |

L'objectif indicatif est de 70 %. Le seul écart, le back-end en bout en bout, vient des chemins
qu'un navigateur ne peut pas déclencher (purge nocturne, pannes de l'antivirus ou du stockage),
qui sont couverts par les tests unitaires et d'intégration. 153 tests unitaires et 108
d'intégration côté back-end, 235 tests unitaires côté front et 45 scénarios de bout en bout
passent tous.

**[SECURITY.md](../SECURITY.md) : scan de sécurité.** Cinq outils : Semgrep (code), Trivy
(dépendances, secrets, images), OWASP Dependency-Check, `bun audit` et OWASP ZAP (application en
fonctionnement, sans puis avec jeton). Deux défauts réels ont été corrigés : une erreur 500 sur
un corps multipart malformé, qui devient un 400, et un en-tête `Cross-Origin-Resource-Policy`
absent. Les alertes d'injection SQL et la CVE-2018-1258 sont des faux positifs, vérifiés à la
main. Les images Docker sont depuis épinglées par digest et scannées chaque semaine
par Trivy en CI ; les vulnérabilités restantes (outil de build du front, une CVE non exploitable
de `gosu` en exception datée) sont acceptées et suivies.

**[PERF.md](../PERF.md) : performance.** Le test de charge k6 du téléchargement par lien (fichier de 10 Mo,
jusqu'à 25 destinataires simultanés, à travers Traefik en HTTPS) ne produit aucune erreur. Les
métadonnées et le ticket répondent en 44 ms au p95, et 95 % des téléchargements dépassent
2 Mo/s. Le débit est limité par le réseau de Docker Desktop (~72 Mo/s au total), pas par l'API,
qui n'utilise qu'un quart d'un cœur. L'image native répond aussi vite que la JVM mais démarre
en 0,28 s au lieu de 1,9 s et consomme 160 Mo au lieu de 455 Mo. La limite par IP a aussi été
vérifiée : 179 requêtes acceptées et 122 refusées, comme le prévoit le seau de jetons. Côté
front, le budget (Core Web Vitals « bons », 500 Ko au total, 300 Ko de JavaScript compressé)
est tenu largement : l'analyse du bundle a montré que tous les composants d'Ionic étaient
embarqués ; les retirer divise le JavaScript initial par deux (141 Ko). Lighthouse donne 99 à
100 en performance et 100 en accessibilité, après correction du contraste de l'orange.

**[MAINTENANCE.md](../MAINTENANCE.md) : maintenance.** Il dresse l'inventaire de ce qui est à
maintenir et fixe les fréquences : en continu pour les signatures antivirus et la détection de
secrets, à chaque pull request pour la CI, chaque semaine pour Dependabot et le re-scan des
images, chaque mois pour le scan complet et le test de charge. Il décrit les procédures (mise à
jour d'une dépendance avec vérification de l'image native, montée de version de PostgreSQL et
de Keycloak, migrations, correctif de sécurité, retour arrière) et les risques associés.

**Qualité au quotidien.** Chaque modification passe par une pull request. La CI y vérifie les
messages de commit (Conventional Commits), compile, lance tous les niveaux de tests et publie
la couverture ; CodeQL analyse le code. ESLint et Prettier (front) sont bloquants. Les points
différés deviennent des issues GitHub.

## 7. Processus d'installation et d'exécution

**Prérequis.**

| Outil | Version |
|---|---|
| Docker avec Docker Compose | récent (Docker Desktop sur macOS et Windows) |
| JDK | 25 (Gradle le télécharge s'il n'en trouve pas) ; GraalVM 25 pour l'image native |
| Bun | 1.4 |
| Android Studio, Xcode | uniquement pour les apps mobiles |

**Installer et lancer.**

```bash
git clone https://github.com/miro93/datashare.git && cd datashare
bun install                    # hook Git des messages de commit
cp .env.example .env           # identifiants de développement
docker compose up -d           # Traefik, PostgreSQL ×2, Keycloak, RustFS, ClamAV

# API (http://localhost:8080, exposée sur https://localhost/api)
cd backend && set -a && . ../.env && set +a && ./gradlew bootRun

# Front (http://localhost:5173, exposé sur https://localhost)
cd frontend && bun install && bun run dev
```

L'application est alors sur **https://localhost** (certificat auto-signé à accepter). Variante
native de l'API : `./gradlew nativeCompile` puis `./build/native/nativeCompile/datashare`.
Apps mobiles : `bun run build && bunx cap sync`, puis `bunx cap open android` ou `ios`.

**Variables d'environnement.**

| Variable | Fichier | Rôle |
|---|---|---|
| `DB_USER`, `DB_PASSWORD` | `.env` | Base applicative (PostgreSQL et API) |
| `KEYCLOAK_DB_USER`, `KEYCLOAK_DB_PASSWORD` | `.env` | Base de Keycloak |
| `KEYCLOAK_ADMIN`, `KEYCLOAK_ADMIN_PASSWORD` | `.env` | Compte administrateur initial de Keycloak |
| `S3_ACCESS_KEY`, `S3_SECRET_KEY` | `.env` | Stockage S3 (RustFS et API) |
| `BIND_ADDRESS` | `.env` (facultatif) | `0.0.0.0` pour tester depuis un appareil du réseau local |
| `DATASHARE_PUBLIC_URL` | environnement de l'API | Adresse publique utilisée dans les liens (défaut `https://localhost`) |
| `DATASHARE_RATE_LIMIT_PER_MINUTE` | environnement de l'API | Limite par IP (défaut 120) |
| `DATASHARE_TRUSTED_PROXIES` | environnement de l'API | Proxys dont l'en-tête `X-Forwarded-For` est accepté |
| `VITE_KEYCLOAK_URL`, `VITE_API_URL` | `frontend/.env` | Adresses pour les apps natives uniquement |

Le fichier `.env` n'est pas versionné ; `.env.example` ne contient que des valeurs de
développement. Le détail est dans le [README](../README.md).

## 8. Utilisation de l'IA dans le développement

J'ai utilisé **Claude Code** (Anthropic), un assistant qui lit le dépôt, lance des commandes et
propose des modifications. près de 9 commits sur 10 du dépôt sont co-signés par l'assistant
(mention `Co-Authored-By`), ce qui rend son usage traçable.

**Posture : une combinaison des deux approches.** Je garde le rôle de référent technique :
c'est moi qui décide de la stack, de l'architecture, du modèle de données, des règles de
sécurité et de chaque choix de conception. L'assistant a pour consigne de me poser la question
plutôt que de trancher à ma place. Pour une user story, il travaille comme un développeur
junior encadré : il rédige une spécification, je la valide, il en tire un plan d'exécution
(`docs/superpowers/specs` et `plans`), puis il implémente sur une branche et ouvre une pull
request. Pour explorer un problème (diagnostic, comparaison d'options), on travaille plutôt
en binôme, en conversation.

**Tâches confiées.**

- Implémentation des user stories, côté API et côté front, à partir des maquettes Figma et du
  contrat OpenAPI.
- Tests : unitaires, d'intégration avec Testcontainers, scénarios Playwright reliés aux
  critères d'acceptation.
- Documentation : README, TESTING, SECURITY, PERF, MAINTENANCE et ce document.
- Scans de sécurité et tests de performance : lancement des outils et premier tri des résultats.

**Supervision et corrections.**

- Chaque modification passe par une pull request que je relis avant de fusionner ; la CI
  (tests, couverture, CodeQL, messages de commit) doit être verte.
- Les choix de conception restent les miens : par exemple, le seuil de débit du test de
  charge, le budget du front ou le traitement de chaque constat de sécurité ont été décidés
  sur proposition argumentée de l'assistant.
- Les points de sécurité sont vérifiés à la main : relecture de la configuration (JWT, CORS,
  limite de débit), et vérification manuelle des alertes des outils avant toute conclusion.
- Tout point laissé de côté devient une issue GitHub, pour que rien ne se perde.

**Apports et limites constatés.**

| Apports | Limites |
|---|---|
| Gain de temps sur l'écriture du code, des tests et de la documentation | Du code s'écartait parfois du contrat OpenAPI, ou ne compilait pas : il a fallu le reprendre |
| Une couverture de tests élevée, plus facile à tenir | Des hypothèses fausses, à vérifier : par exemple un scénario de limite de débit mal calibré, corrigé après lecture du code |
| Une rigueur de forme constante : commits conventionnels, documentation à jour | L'assistant prenait des décisions sans demander, d'où la règle « il propose, je décide » |
| Des propositions d'outils et de pistes à évaluer | Les outils de scan, et l'assistant qui les lit, remontent des faux positifs qu'il faut trier à la main |

En bilan, l'IA accélère surtout l'exécution, mais ne dispense ni de la conception ni de la
vérification : la qualité du résultat dépend de la précision des consignes et de la relecture.
