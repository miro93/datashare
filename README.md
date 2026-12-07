# DataShare

Prototype de plateforme de transfert sécurisé de fichiers : un utilisateur dépose un fichier
et obtient un lien de téléchargement temporaire.

## Organisation du dépôt

| Dossier | Contenu |
|---|---|
| `backend/` | API REST — Spring Boot 4.2, Java 25, Gradle (Kotlin DSL), image native GraalVM |
| `frontend/` | Client web et mobile — Vue 3, Ionic, Capacitor (`android/`, `ios/`), Bun |
| `infra/` | Configuration de Traefik, de ClamAV et de Keycloak (realm, thème de connexion) |
| `docs/` | [Architecture](docs/architecture.md), [MCD](docs/mcd.md), [contrat OpenAPI](docs/openapi.yaml) |
| `compose.yaml` | Environnement de développement : Traefik, PostgreSQL, Keycloak, RustFS (S3), ClamAV |

## Prérequis

- Docker avec Docker Compose
- Un JDK 25 (Gradle le télécharge s'il n'en trouve pas) ; GraalVM 25 pour la compilation native
- Bun 1.4

## Messages de commit

Les commits suivent [Conventional Commits](https://www.conventionalcommits.org). Un hook Git
(husky + commitlint) refuse les messages non conformes, et la CI vérifie tous les commits de
chaque pull request. À faire une fois après le clonage :

```bash
bun install        # à la racine du dépôt : installe et active le hook
```

## Démarrer l'environnement

```bash
cp .env.example .env        # identifiants de développement, à adapter
docker compose up -d
```

| Service | Adresse |
|---|---|
| Application (via Traefik) | https://localhost |
| Keycloak, realm `datashare` | https://localhost/auth/realms/datashare |
| Console d'administration Keycloak | http://localhost:8081/auth/admin (machine locale uniquement) |
| PostgreSQL | `localhost:5432` |
| Stockage S3 (RustFS) | `localhost:9000` |
| ClamAV | `localhost:3310` |

Traefik utilise un certificat auto-signé en développement : le navigateur affiche un
avertissement à accepter.

## Lancer les applications

```bash
# API sur http://localhost:8080, exposée sur https://localhost/api
# (les identifiants de la base viennent du fichier .env)
cd backend && set -a && . ../.env && set +a && ./gradlew bootRun

# Front sur http://localhost:5173, exposé sur https://localhost
cd frontend && bun install && bun run dev
```

## Vérifier

```bash
cd backend && ./gradlew build                                  # compilation et tests (Docker requis : Testcontainers)
cd frontend && bun run lint && bun run test:unit && bun run build
```

Le plan de tests complet, les rapports de couverture et leurs résultats sont dans
[TESTING.md](TESTING.md).

Tests de bout en bout (inscription et connexion dans un vrai navigateur, à travers Traefik).
L'environnement Docker et l'API doivent être démarrés :

```bash
cd frontend && bunx playwright install chromium && bun run test:e2e
```

## Authentification

- **Inscription et connexion** (US03, US04) : pages servies par Keycloak avec le thème
  `infra/keycloak/themes/datashare`, conforme aux maquettes. Le front utilise `keycloak-js`
  (flux « authorization code » avec PKCE) et l'API valide le JWT reçu.
- **Profil** : `GET /api/v1/me` renvoie l'utilisateur du jeton et le crée en base à sa
  première requête (table `utilisateur`, migration Flyway).
- **Apps natives** : la connexion s'ouvre dans le navigateur du système et revient dans l'app,
  sur la page demandée, par le lien `io.github.miro93.datashare://callback` ; les jetons sont conservés dans le
  stockage chiffré de l'appareil. Les adresses de Keycloak et de l'API se règlent dans
  `frontend/.env` (voir `frontend/.env.example`).

## Image native

```bash
cd backend && GRAALVM_HOME=/chemin/vers/graalvm-25 ./gradlew nativeCompile
./build/native/nativeCompile/datashare
```

## Applications mobiles

```bash
cd frontend && bun run build && bunx cap sync
bunx cap open android      # Android Studio
bunx cap open ios          # Xcode
```

## Sécurité du socle

- **API** : fermée par défaut, JWT Keycloak obligatoire (signature, émetteur, audience, sujet UUID), CORS
  restreint, en-têtes de sécurité, limite de requêtes par adresse IP (`backend/.../security`).
- **Keycloak** : realm `datashare` importé depuis `infra/keycloak/datashare-realm.json`
  (politique de mot de passe, anti-force brute, PKCE obligatoire, sessions).
  `infra/keycloak/password-blacklist.txt` est la liste des 100 000 mots de passe les plus
  compromis publiée par le NCSC britannique, reprise du projet SecLists (licence MIT).
- **ClamAV** : limites d'analyse portées à 1 Go dans `infra/clamav/clamd.conf`.
- **Traefik** : HTTPS forcé, HSTS, limite anti-flood, aucun accès au socket Docker.
- **Dépôt** : Dependabot (dont les digests des images Docker), CodeQL, scan Trivy hebdomadaire
  des images, détection de secrets avec blocage des push.

Le détail est dans [docs/architecture.md](docs/architecture.md), section « Sécurisation des échanges ».
