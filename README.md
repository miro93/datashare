# DataShare

Prototype de plateforme de transfert sécurisé de fichiers : un utilisateur dépose un fichier
et obtient un lien de téléchargement temporaire.

## Organisation du dépôt

| Dossier | Contenu |
|---|---|
| `backend/` | API REST — Spring Boot 4.2, Java 25, Gradle (Kotlin DSL), image native GraalVM |
| `frontend/` | Client web et mobile — Vue 3, Ionic, Capacitor (`android/`, `ios/`), Bun |
| `infra/` | Configuration de Traefik et du realm Keycloak pour le développement |
| `docs/` | [Architecture](docs/architecture.md), [MCD](docs/mcd.md), [contrat OpenAPI](docs/openapi.yaml) |
| `compose.yaml` | Environnement de développement : Traefik, PostgreSQL, Keycloak, RustFS (S3), ClamAV |

## Prérequis

- Docker avec Docker Compose
- Un JDK 25 (Gradle le télécharge s'il n'en trouve pas) ; GraalVM 25 pour la compilation native
- Bun 1.4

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
cd backend && ./gradlew bootRun

# Front sur http://localhost:5173, exposé sur https://localhost
cd frontend && bun install && bun run dev
```

## Vérifier

```bash
cd backend && ./gradlew build                                  # compilation et tests
cd frontend && bun run lint && bun run test:unit && bun run build
```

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
