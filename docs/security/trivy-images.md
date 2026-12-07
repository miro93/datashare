# Trivy — images Docker de compose.yaml (2026-12-07)

| Image | Scan | CRITICAL | HIGH | MEDIUM | LOW | Corrigeables (C/H) |
|---|---|---|---|---|---|---|
| `clamav/clamav-debian:1.5` | avant pull | 5 | 153 | 217 | 162 | 4/98 |
| `postgres:18-alpine` | avant pull | 1 | 39 | 44 | 16 | 1/39 |
| `quay.io/keycloak/keycloak:26.8.2` | avant pull | 0 | 5 | 36 | 33 | 0/4 |
| `rustfs/rustfs:1.0.7` | avant pull | 0 | 7 | 4 | 6 | 0/7 |
| `traefik:v3.8` | avant pull | 0 | 7 | 11 | 10 | 0/7 |
| `clamav/clamav-debian:1.5` | après pull | 1 | 56 | 100 | 138 | 0/1 |
| `postgres:18-alpine` | après pull | 1 | 39 | 44 | 16 | 1/39 |
| `quay.io/keycloak/keycloak:26.8.2` | après pull | 0 | 2 | 30 | 33 | 0/1 |
| `rustfs/rustfs:1.0.7` | après pull | 0 | 7 | 4 | 6 | 0/7 |
| `traefik:v3.8` | après pull | 0 | 7 | 11 | 10 | 0/7 |

## Après épinglage par digest (issue #40)

Tags exacts : `traefik:v3.8.0`, `postgres:18.7-alpine`, `keycloak:26.8.2`, `rustfs:1.0.7`,
`clamav-debian:1.5.5`. Scan du workflow `trivy-images.yml`, avec l'exception datée de
`.trivyignore.yaml` (CVE-2025-68121, `gosu`).

| Image | CRITICAL | HIGH | CRITICAL corrigeables |
|---|---|---|---|
| `clamav/clamav-debian:1.5.5` | 1 | 56 | 0 |
| `postgres:18.7-alpine` | 0 | 39 | 0 |
| `quay.io/keycloak/keycloak:26.8.2` | 0 | 2 | 0 |
| `rustfs/rustfs:1.0.7` | 0 | 7 | 0 |
| `traefik:v3.8.0` | 0 | 7 | 0 |
