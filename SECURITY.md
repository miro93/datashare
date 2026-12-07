# Sécurité

Ce document présente le scan de sécurité de DataShare, ses résultats et les décisions prises
pour chaque constat. Les mesures de sécurité de l'application (authentification, en-têtes,
limites) sont décrites dans le [README](README.md#sécurité-du-socle) et dans
[docs/architecture.md](docs/architecture.md).

## Signaler une vulnérabilité

Merci de ne pas ouvrir d'issue publique. Utiliser le signalement privé de GitHub :
onglet **Security** du dépôt, puis **Report a vulnerability**. Une première réponse est donnée
sous 7 jours.

## Scan du 7 décembre 2026

### Périmètre et outils

L'analyse combine des outils complémentaires : chacun voit ce que les autres ne voient pas.

| Outil | Version | Type d'analyse | Cible |
|---|---|---|---|
| [Semgrep](https://semgrep.dev) | 1.169.0 | Statique du code (SAST) | `backend/src`, `frontend/src`, `compose.yaml`, `infra`, `.github` |
| [Trivy](https://trivy.dev) | 0.77.0 | Dépendances, secrets, images | dépôt, JAR du back-end, 5 images Docker |
| [OWASP Dependency-Check](https://owasp.org/www-project-dependency-check/) | 13.0.0 | Dépendances (base NVD) | JAR du back-end |
| `bun audit` | Bun 1.4.4 | Dépendances (base GitHub Advisory) | `frontend/bun.lock` |
| [OWASP ZAP](https://www.zaproxy.org) | 2.17.1 | Dynamique (DAST) | front et API en fonctionnement, via Traefik en HTTPS |

ZAP a été lancé trois fois : un scan *baseline* passif du front, puis un scan actif de l'API à
partir du contrat [docs/openapi.yaml](docs/openapi.yaml), d'abord sans jeton puis avec le JWT
d'un compte de test. Le jeton a été obtenu sans modifier le realm versionné : le *password
grant* a été activé quelques secondes sur l'instance Keycloak locale, puis désactivé.

Les rapports bruts sont dans [docs/security/](docs/security/).

### Résultats

| Outil | Constats | Après analyse |
|---|---|---|
| Semgrep | 0 sur 110 fichiers | — |
| Trivy, dépôt | 0 vulnérabilité en production, 0 secret | — |
| Trivy, JAR du back-end | 0 sur 135 bibliothèques | — |
| Dependency-Check | 2 HIGH (CVE-2018-1258) | faux positif |
| `bun audit` | 25 (19 high, 5 moderate, 1 low) | dépendances de développement ; 1 corrigée, 24 acceptées |
| Trivy, images Docker | voir [trivy-images.md](docs/security/trivy-images.md) | images mises à jour, reste suivi |
| ZAP *baseline* front | 1 avertissement informatif, 67 règles réussies | — |
| ZAP API sans jeton | 1 alerte haute (injection SQL), 119 règles réussies | faux positif |
| ZAP API avec jeton | 3 alertes, 118 règles réussies | 2 corrigées, 1 faux positif |

### Analyse et décisions

#### Corrigé : erreur 500 sur un corps multipart malformé

ZAP a envoyé un corps multipart tronqué à `POST /api/v1/files`, qui est ouvert aux anonymes,
et à `PUT /api/v1/me/avatar`. L'exception de Tomcat n'était pas gérée : l'API répondait 500 et
écrivait une trace complète dans les journaux. La réponse ne révélait rien, mais n'importe qui
pouvait remplir les journaux et fausser les alertes sur les erreurs serveur.

**Décision :** corrigé ([PR #36](https://github.com/miro93/datashare/pull/36)). L'API répond
désormais 400 au format `application/problem+json`. Un fichier trop volumineux garde son 413.
Le test `MalformedMultipartTests` passe par un vrai port HTTP, car MockMvc ne passe pas par
l'analyseur multipart de Tomcat et n'aurait pas reproduit le problème.

#### Corrigé : en-tête `Cross-Origin-Resource-Policy` absent (risque faible)

**Décision :** l'API envoie `Cross-Origin-Resource-Policy: same-origin` (PR #36). Aucune page
tierce ne peut plus inclure une réponse de l'API dans un `<img>` ou un `<script>`. Les appels
`fetch` en CORS et les téléchargements par navigation ne sont pas concernés. On a vérifié que
le front ne charge aucune ressource de l'API de cette façon.

#### Faux positif : injection SQL (ZAP)

ZAP signale une injection booléenne sur les champs `file`, `password`, `expiresInDays` et
`tags` de l'upload, et sur `file` de l'avatar. Rejouées à la main, les requêtes `AND 1=1` et
`OR 1=1` reçoivent exactement la même réponse (400, même corps). ZAP a donc comparé une réponse
qui variait pour une autre raison, sans doute la limite de débit. De plus, aucune requête SQL
du back-end n'est construite par concaténation : toutes passent par des paramètres nommés
(Spring Data JDBC, `JdbcClient`).

**Décision :** pas d'action.

#### Faux positif : CVE-2018-1258 (Dependency-Check)

Cette faille touche Spring Framework 5.0.5 utilisé avec Spring Security (2018). Dependency-Check
la rattache à `spring-security-core` et `spring-security-oauth2-resource-server` 7.2.0 par
une correspondance trop large d'identifiant CPE. Trivy, qui s'appuie sur les avis de sécurité
Maven, ne signale rien sur ces bibliothèques.

**Décision :** pas d'action. Limite de ce scan : l'analyseur Maven Central de Dependency-Check
n'a pas pu se connecter, ce qui peut produire d'autres faux positifs ou des oublis. Trivy et
Dependabot couvrent les mêmes dépendances.

#### Accepté : vulnérabilités `bun audit` dans des dépendances de développement

`bun audit fix` a corrigé `minimatch` (PR #36). Les 24 restantes viennent presque toutes de
`tar@7`, tiré par `@capacitor/cli`, l'outil qui synchronise les apps Android et iOS. Le
correctif n'existe qu'en `tar@8`, et même la dernière version de `@capacitor/cli` (9.1.0)
impose `tar@^7`. Ce paquet ne fait pas partie du code livré (Trivy, qui ignore les
dépendances de développement, ne signale rien) et n'extrait que les modèles de Capacitor.

**Décision :** risque accepté, suivi dans l'[issue #41](https://github.com/miro93/datashare/issues/41).
Forcer `tar@8` par un `overrides` pourrait casser les commandes `cap`.

#### Suivi : images Docker

Les images de `compose.yaml` contiennent des vulnérabilités dans leurs systèmes de base
(Alpine, Debian, RHEL) ou dans des binaires tiers, comme `gosu` dans l'image PostgreSQL. Aucune
ne touche le code de DataShare. Un `docker compose pull` a fait passer ClamAV de 5 CRITICAL et
153 HIGH à 1 et 56, et Keycloak de 5 HIGH à 2. Restent notamment 1 CRITICAL dans `gosu` de
`postgres:18-alpine` (corrigé en amont, image pas encore reconstruite) et 1 CRITICAL sans
correctif dans `libxml2` de ClamAV.

**Décision :** images mises à jour, puis, avec l'[issue #40](https://github.com/miro93/datashare/issues/40) :

- chaque image est **épinglée par tag exact et digest** dans `compose.yaml`
  (`postgres:18.7-alpine@sha256:…`) : tous les environnements lancent les mêmes octets, et
  Dependabot propose les nouveaux digests chaque semaine ;
- le workflow `trivy-images.yml` **scanne les images chaque lundi** et à chaque pull request qui
  touche `compose.yaml`. Il échoue sur une CRITICAL corrigeable ;
- la CVE-2025-68121 de `gosu` fait l'objet d'une **exception datée** (`.trivyignore.yaml`, jusqu'au
  7 janvier 2027). `gosu` ne sert qu'à abandonner les droits root au démarrage et n'ouvre aucune
  connexion TLS : la faille n'est pas exploitable. PostgreSQL 19 embarque le même binaire, donc
  monter de version ne la corrige pas ([#49](https://github.com/miro93/datashare/issues/49)).

Après épinglage : 1 CRITICAL sans correctif (ClamAV, `libxml2`), 0 CRITICAL corrigeable hors
exception (voir [trivy-images.md](docs/security/trivy-images.md)).

#### Informatif

- *Non-Storable Content* : les réponses de l'API portent `Cache-Control: no-store`, c'est voulu
  (données personnelles et liens privés).
- *Sensitive Information in URL* : le ticket de téléchargement passe dans l'URL de
  `GET /downloads/{token}/content`, car le navigateur télécharge par simple navigation. Le
  ticket est à usage unique et expire après 5 minutes, et l'API envoie
  `Referrer-Policy: no-referrer`.

## Protections vérifiées pendant les tests

- Le JWT est contrôlé (signature, émetteur, audience ; depuis l'issue #27, un sujet qui n'est pas un
  UUID est aussi refusé avec 401) : un jeton émis par Keycloak sur une autre
  adresse (`127.0.0.1:8081` au lieu de `https://localhost`) est refusé avec 401.
- Limite de débit par adresse IP : sur 301 requêtes envoyées en 30 s depuis une seule adresse,
  179 passent et 122 reçoivent 429 avec `Retry-After`, comme le prévoit le seau de 120 jetons
  rechargé à 2 par seconde (voir [PERF.md](PERF.md)).
- L'upload anonyme est voulu (US07) : `permitAll` dans `SecurityConfig` et `security: []` dans
  le contrat.

## Relancer le scan

Prérequis : Docker, l'environnement démarré (`docker compose up -d`), l'API et le front lancés.

```bash
# SAST
docker run --rm -v "$PWD":/src:ro -w /src semgrep/semgrep semgrep scan --metrics=off \
  --config p/default --config p/java --config p/typescript --config p/docker-compose \
  backend/src frontend/src compose.yaml infra .github

# Dépendances du dépôt (prod), secrets, puis JAR du back-end
docker run --rm -v "$PWD":/src:ro aquasec/trivy fs --scanners vuln,secret,misconfig \
  --skip-dirs /src/node_modules --skip-dirs /src/frontend/node_modules /src
(cd backend && ./gradlew bootJar)
docker run --rm -v "$PWD/backend/build/libs":/jars:ro aquasec/trivy rootfs /jars

# Images Docker (après docker compose pull)
docker run --rm -v /var/run/docker.sock:/var/run/docker.sock aquasec/trivy image postgres:18-alpine

# Dépendances du front
(cd frontend && bun audit)

# Dependency-Check : clé d'API NVD gratuite exigée, lue depuis un fichier, jamais affichée
docker run --rm -v odc-data:/usr/share/dependency-check/data -v "$PWD/backend/build/libs":/src:ro \
  owasp/dependency-check --nvdApiKey "$(cat ~/.config/nvd_api_key)" --scan /src --format HTML

# DAST : front, puis API à partir du contrat (serveur de dev pointé sur host.docker.internal)
docker run --rm -v "$PWD/docs":/zap/wrk zaproxy/zap-stable zap-baseline.py -t https://host.docker.internal/
docker run --rm -e ZAP_AUTH_HEADER_VALUE="Bearer <jwt>" -e ZAP_AUTH_HEADER_SITE=host.docker.internal \
  -v "$PWD/docs":/zap/wrk zaproxy/zap-stable zap-api-scan.py -t /zap/wrk/openapi.yaml -f openapi
```

En continu, sans action manuelle : CodeQL à chaque pull request et chaque lundi, scan Trivy des
images chaque lundi, Dependabot chaque semaine (y compris les digests des images), détection de
secrets avec blocage des push (voir [MAINTENANCE.md](MAINTENANCE.md)).
