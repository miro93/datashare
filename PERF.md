# Performance

Ce document présente le test de charge du téléchargement par lien, la comparaison de l'API en
JVM et en image native, la vérification de la limite de débit, et le budget de performance du
front. Mesures du 7 décembre 2026 ; les sorties brutes sont dans [docs/perf/](docs/perf/).

## Environnement de mesure

| Élément | Valeur |
|---|---|
| Machine | Apple M5, 10 cœurs, 16 Go, macOS 27.2 |
| Docker | Docker Desktop 29.9.2 (10 CPU, 8 Go alloués) |
| Services | `compose.yaml` : Traefik, PostgreSQL, Keycloak, RustFS, ClamAV |
| API | Lancée sur la machine, en JVM (`java -jar`) puis en image native GraalVM |
| Outil de charge | [k6](https://k6.io) v2.4.0 dans un conteneur, à travers Traefik en HTTPS |

Tout tourne sur la même machine. Les chiffres valent pour comparer des versions entre elles,
pas pour prédire la production.

## Test de charge : téléchargement par lien (US02)

### Scénario

Script : [perf/k6/download.js](perf/k6/download.js). Avant la charge, k6 dépose un fichier
anonyme de **10 Mo** de contenu aléatoire, donc incompressible. Chaque utilisateur virtuel
suit ensuite le parcours d'un destinataire, en boucle :

1. `GET /api/v1/downloads/{token}` : métadonnées du lien ;
2. `POST /api/v1/downloads/{token}/tickets` : ticket de téléchargement ;
3. `GET /api/v1/downloads/{token}/content?ticket=…` : contenu complet, dont la taille est
   vérifiée.

Montée en charge : 10 utilisateurs simultanés pendant 1 min 30 s, puis 25 pendant 1 min 30 s,
puis descente, soit 3 min 30 s en tout. Pendant ce test, la limite par IP de l'API est relevée
(`DATASHARE_RATE_LIMIT_PER_MINUTE=1000000`), car k6 envoie tout depuis une seule adresse.
Elle est vérifiée à part, plus bas.

### Seuils

| Mesure | Seuil | Pourquoi |
|---|---|---|
| Requêtes en erreur | < 1 % | Le service doit rester disponible sous charge |
| Métadonnées, p95 | < 200 ms | Page de téléchargement affichée sans attente perceptible |
| Ticket, p95 | < 300 ms | Inclut la vérification du mot de passe quand il y en a un |
| Débit de chaque téléchargement, 5e centile | ≥ 2 Mo/s | 95 % des destinataires téléchargent à 2 Mo/s ou plus |
| Vérifications (statut, taille) | > 99 % | Le contenu reçu est complet |

Pour le contenu, le seuil porte sur un débit et non sur une durée. Une durée dépend de la
taille du fichier : 2 s conviennent pour 10 Mo, pas pour 1 Go. Le premier seuil essayé,
« p95 < 2 s », échouait pour une raison étrangère à l'API (voir l'interprétation).

### Résultats

| Mesure | JVM | Image native |
|---|---|---|
| Requêtes (en 3 min 30 s) | 4 396 | 4 342 |
| Requêtes en erreur | 0 % | 0 % |
| Métadonnées, p95 | 44 ms ✓ | 45 ms ✓ |
| Ticket, p95 | 44 ms ✓ | 44 ms ✓ |
| Débit par téléchargement, 5e centile | 2,64 Mo/s ✓ | 2,44 Mo/s ✓ |
| Débit par téléchargement, médiane | 6,5 Mo/s | 5,9 Mo/s |
| Débit total reçu par k6 | 73 Mo/s | 72 Mo/s |
| Mémoire de l'API (RSS max) | 455 Mo | 160 Mo |
| CPU moyen de l'API | 27 % d'un cœur | 19 % d'un cœur |
| Démarrage de l'API | 1,9 s (5,7 s au premier lancement) | 0,28 s |

Sorties de k6 : [k6-jvm.txt](docs/perf/k6-jvm.txt), [k6-natif.txt](docs/perf/k6-natif.txt).
Mémoire et CPU : [ressources-api.txt](docs/perf/ressources-api.txt).

### Interprétation

**Le goulot est la bande passante, pas l'API.** Un téléchargement seul de 10 Mo prend 0,04 s
en appelant l'API directement (~245 Mo/s) et 0,10 s à travers Traefik (~100 Mo/s). Sous
charge, le débit total plafonne à ~72 Mo/s, que l'API soit en JVM ou en natif, alors que l'API
n'utilise qu'un quart d'un cœur. Ce plafond vient du réseau de Docker Desktop : chaque octet
passe de RustFS à l'API, de l'API à Traefik puis de Traefik à k6, en traversant plusieurs fois
la machine virtuelle de Docker. À 25 téléchargements simultanés, chacun reçoit environ
72 / 25 ≈ 2,9 Mo/s, d'où le 5e centile mesuré entre 2,4 et 2,6 Mo/s.

**Les étapes légères restent rapides sous charge :** 44 ms au p95 pour les métadonnées et le
ticket, alors que 25 téléchargements de 10 Mo tournent en parallèle. La base et la logique
métier ne sont pas en cause.

**JVM ou natif.** À chaud, les deux donnent les mêmes temps de réponse, car le débit dépend du
réseau. L'image native apporte autre chose : un démarrage en 0,28 s au lieu de 1,9 à 5,7 s, et
une mémoire presque trois fois plus faible (160 Mo contre 455 Mo). C'est ce qui compte pour un
hébergement facturé à la mémoire ou qui redémarre souvent (mise à l'échelle, déploiements).

**Démarrage à froid de la JVM.** Lors du tout premier test, la JVM juste démarrée affichait
191 ms au p95 sur les métadonnées et 12 s sur le contenu
([k6-jvm-premier-lancement.txt](docs/perf/k6-jvm-premier-lancement.txt)). Le compilateur JIT
n'avait pas encore optimisé le code et les caches de RustFS étaient vides. Les mesures
ci-dessus ont été refaites dans les mêmes conditions pour les deux variantes.

**Pistes pour la production.** Le transfert du contenu à travers l'API limite le débit.
Rediriger le navigateur vers une URL S3 présignée de courte durée, délivrée en échange du
ticket, déchargerait l'API et Traefik. Il faudrait alors re-vérifier l'usage unique du ticket.

## Vérification de la limite de débit

Script : [perf/k6/rate-limit.js](perf/k6/rate-limit.js), avec la limite normale (120 requêtes
par minute et par IP). k6 envoie 10 requêtes par seconde pendant 30 s depuis une seule adresse.
La limite est un seau Bucket4j de 120 jetons, rechargé en continu à 2 jetons par seconde :
environ 120 + 2 × 30 = 180 requêtes doivent passer.

| Mesure | Attendu | Mesuré |
|---|---|---|
| Requêtes acceptées (200) | ~180 | 179 ✓ |
| Requêtes refusées (429) | ~120 | 122 ✓ |
| `Retry-After` sur chaque 429 | oui | oui ✓ |

Sortie : [k6-limite-debit.txt](docs/perf/k6-limite-debit.txt). Une première version du
scénario attendait 120 requêtes acceptées : elle ignorait la recharge continue du seau. Le
limiteur était correct, c'est le scénario qui a été corrigé.

## Budget de performance du front

Mesures avec Lighthouse 13.7.0 (profil mobile simulé, réglages par défaut) sur le **build de
production** (`bun run build`) servi derrière Traefik en HTTPS, comme en production. Les
colonnes « avant » datent du premier scan ; les colonnes « après » suivent les corrections des
issues #42, #43 et #44 (même jour).

| Indicateur | Budget | Accueil avant | Accueil après | Téléch. avant | Téléch. après |
|---|---|---|---|---|---|
| Score Performance | ≥ 90 | 94 | 99 ✓ | 100 | 100 ✓ |
| Largest Contentful Paint (LCP) | ≤ 2,5 s | 2,5 s | 1,6 s ✓ | 0,9 s | 1,5 s ✓ |
| Total Blocking Time (TBT) | ≤ 200 ms | 0 ms | 10 ms ✓ | 0 ms | 30 ms ✓ |
| Cumulative Layout Shift (CLS) | ≤ 0,1 | 0,005 | 0,005 ✓ | 0,039 | 0,001 ✓ |
| Poids total transféré | ≤ 500 Ko | 396 Ko | 241 Ko ✓ | 396 Ko | 246 Ko ✓ |
| JavaScript initial (gzip) | ≤ 300 Ko | 299 Ko | 141 Ko ✓ | 299 Ko | 144 Ko ✓ |
| Score Accessibilité | 100 | 100 | 100 ✓ | 95 | 100 ✓ |

Les seuils de LCP, TBT et CLS sont ceux que Google qualifie de « bons » pour les Core Web
Vitals. Rapports complets (après) :
[lighthouse-accueil.html](docs/perf/lighthouse-accueil.html),
[lighthouse-telechargement.html](docs/perf/lighthouse-telechargement.html).

**Lecture.** Le premier scan tenait le budget de justesse : un seul fichier JavaScript de
1,3 Mo (299 Ko compressé). Sa composition, mesurée avec les source maps, montrait que 1 066 Ko
venaient d'`@ionic/core` : `@ionic/vue` importe ses 80 composants et le paquet ne se déclare pas
sans effets de bord, donc le bundler les gardait tous, même inutilisés (`ion-datetime`,
`ion-range`…). Déclarer ces modules sans effets de bord dans `vite.config.ts`, et charger
Mon espace et le téléchargement à la demande, divise le JavaScript initial par deux
([#44](https://github.com/miro93/datashare/issues/44)). Les 45 scénarios de bout en bout ont été
rejoués sur ce build de production. Les variations de LCP entre 0,9 et 1,6 s viennent de la
simulation de Lighthouse : la marge reste large.

Le contraste du bouton de téléchargement est corrigé
([#42](https://github.com/miro93/datashare/issues/42)). Le score SEO atteint 100 sur l'accueil
(`robots.txt` valide et meta description, [#43](https://github.com/miro93/datashare/issues/43)).
Il tombe volontairement à 66 sur une page de téléchargement : la page porte `noindex`, car un
lien privé ne doit pas être indexé, et Lighthouse compte ce choix comme une erreur.

Une première mesure sur `vite preview` (`http://localhost:4173`) donnait des chiffres faux :
le front y appelait l'API sur une autre origine, refusée par CORS. Seule la mesure à travers
Traefik est retenue.

## Relancer les mesures

Prérequis : `docker compose up -d`, le front construit et servi sur le port 5173
(`bun run build && bunx vite preview --port 5173`) et l'API lancée.

```bash
# Test de charge (API lancée avec DATASHARE_RATE_LIMIT_PER_MINUTE=1000000)
docker run --rm -v "$PWD/perf/k6":/scripts:ro -e BASE_URL=https://host.docker.internal \
  grafana/k6 run /scripts/download.js

# Limite de débit (API relancée avec sa limite normale ; TOKEN = jeton d'un lien existant)
docker run --rm -v "$PWD/perf/k6":/scripts:ro -e BASE_URL=https://host.docker.internal \
  -e TOKEN=<jeton> grafana/k6 run /scripts/rate-limit.js

# Budget front
bunx lighthouse https://localhost/ --chrome-flags="--headless=new --ignore-certificate-errors" \
  --output=html --output-path=lighthouse-accueil.html
```

La mémoire et le CPU de l'API se relèvent pendant le test avec
`ps -o rss=,%cpu= -p <pid de l'API>`. Une mesure par mois et après chaque changement important
du parcours de téléchargement est prévue dans [MAINTENANCE.md](MAINTENANCE.md).
