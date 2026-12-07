# DataShare — Architecture de la solution

Plateforme de transfert sécurisé de fichiers : un utilisateur dépose un fichier et obtient
un lien de téléchargement temporaire.

## 1. Vue d'ensemble

![Vue d'ensemble : clients, Traefik, front, API, Keycloak](diagrams/architecture-vue-ensemble.svg)

Le bloc « Services internes » est détaillé dans le second schéma :

![Réseau interne : API, ClamAV, PostgreSQL, S3, Keycloak](diagrams/architecture-reseau-interne.svg)

Les sources éditables des schémas sont les fichiers HTML du dossier [`diagrams/`](diagrams/).

### Légende

| Symbole | Signification |
|---|---|
| Bloc corail | Composant central : l'API |
| Bloc blanc | Service applicatif (conteneur) |
| Bloc gris | Client (premier schéma) ou stockage persistant (second schéma) |
| Bloc en pointillés | Groupe de services détaillé dans le second schéma |
| Flèche bleue | Flux HTTPS venant des clients |
| Flèche pleine | Flux interne, avec son protocole ou son chemin de routage |
| Flèche pointillée | Appel ponctuel : l'API récupère les clés de signature des JWT (JWKS) |
| Cadre « Réseau interne » | Services non exposés, joignables uniquement à travers Traefik ou entre eux |

## 2. Briques logicielles

| Brique | Technologie | Rôle |
|---|---|---|
| Client web | Vue + Ionic | Interface responsive conforme aux maquettes Figma |
| Clients mobiles | Vue + Ionic + Capacitor | Même code que le web, empaqueté en apps Android et iOS |
| Reverse proxy | Traefik | Point d'entrée unique, terminaison HTTPS, routage vers le front, l'API et Keycloak |
| API | Spring Boot, Java 25, image native GraalVM | Règles métier, contrôle des fichiers, limitation par IP, purge planifiée |
| Authentification | Keycloak | Inscription, connexion, stockage des mots de passe, émission des JWT |
| Antivirus | ClamAV (clamd) | Analyse de chaque fichier avant stockage |
| Base applicative | PostgreSQL | Métadonnées des fichiers, tags, profils |
| Base Keycloak | PostgreSQL dédié | Comptes et sessions Keycloak |
| Stockage | S3 (RustFS en dev, AWS S3 en prod) | Contenu des fichiers et avatars, chiffré au repos (SSE) |

L'ensemble est décrit dans un Docker Compose pour le développement et la démonstration.

## 3. Sécurisation des échanges

- **HTTPS partout côté client** : Traefik termine TLS ; aucun service interne n'est exposé.
- **Authentification** : OpenID Connect, flux « authorization code » avec PKCE, sur les pages
  de Keycloak (thème aligné sur les maquettes). Le client envoie ensuite le JWT dans
  l'en-tête `Authorization: Bearer`.
- **Vérification du JWT** : l'API valide la signature avec les clés publiques de Keycloak,
  sans appeler Keycloak à chaque requête.
- **Contrôle des fichiers à l'upload** : taille maximale 1 Go, liste noire d'extensions,
  vérification du type réel du contenu, puis analyse ClamAV. Un fichier infecté est rejeté
  sans trace ; si ClamAV est indisponible, l'upload est refusé.
- **Liens de téléchargement** : jeton aléatoire de 128 bits, non prédictible.
- **Limitation par IP, à deux niveaux** : Traefik applique une limite anti-flood globale ;
  l'API applique une limite par adresse IP (Bucket4j), à laquelle s'ajouteront des règles
  fines sur la consultation des liens, la saisie des mots de passe de fichiers et les
  uploads anonymes. Les compteurs de l'API sont en mémoire, donc valables pour une seule
  instance.
- **API fermée par défaut** : toute requête sans JWT valide (signature, expiration, émetteur,
  audience `datashare-api`, sujet UUID) est refusée, sauf les endpoints publics listés explicitement.
  CORS limité aux origines du front et des apps, en-têtes de sécurité stricts, erreurs sans
  détail interne.
- **Comptes** : mot de passe de 8 caractères minimum avec majuscule, minuscule, chiffre et
  caractère spécial, différent de l'email et absent de la liste des 100 000 mots de passe les
  plus compromis (NCSC) ; blocage temporaire après 5 échecs de connexion ; jeton d'accès de
  5 minutes avec rotation du jeton de renouvellement.
- **Console d'administration Keycloak** : jamais routée par Traefik, accessible uniquement
  depuis la machine qui héberge Keycloak.
- **HTTPS et Keycloak** : HTTPS est obligatoire pour tout accès externe au realm ; seul le
  réseau interne (l'API qui récupère les clés de signature) peut le joindre en HTTP.
- **Mots de passe** : ceux des comptes sont hashés par Keycloak ; ceux des fichiers sont
  hashés par l'API et jamais restitués.
- **Chiffrement au repos** : chiffrement côté serveur activé sur le bucket S3.

## 4. Flux principaux

### Dépôt d'un fichier

![Séquence du dépôt d'un fichier](diagrams/sequence-upload.svg)

### Téléchargement par lien

![Séquence du téléchargement par lien](diagrams/sequence-download.svg)

Un lien inconnu renvoie 404 et un lien expiré 410 dès la consultation des métadonnées.

### Expiration

Une tâche planifiée dans l'API s'exécute chaque jour :

- fichier d'un utilisateur connecté : le contenu est supprimé de S3, les métadonnées restent
  dans l'historique avec l'état « expiré » jusqu'à ce que l'utilisateur les supprime ;
- fichier déposé anonymement : le contenu et les métadonnées sont supprimés.

Entre l'expiration et le passage de la purge, l'API refuse déjà le téléchargement en
comparant la date d'expiration à l'heure courante. La purge traite les lignes par lots de
100. Une clé de stockage dont la suppression échoue reste en file, reportée de plus en plus
loin (1 min, 2, 4… jusqu'à 1 jour) pour laisser passer les autres ; elle est signalée dans les
journaux à partir de 10 essais. Si le stockage lui-même est en panne, un circuit breaker
(Resilience4j) suspend les suppressions pendant 10 minutes au lieu d'insister sur chaque clé.

## 5. Points d'attention

- **ClamAV et 1 Go** : les limites par défaut de clamd (100 Mo pour un flux) doivent être
  relevées (`StreamMaxLength`, `MaxFileSize`, `MaxScanSize`) ; le plafond réel de ClamAV est
  d'environ 2 Go par fichier.
- **Image native** : la compilation GraalVM est plus longue et impose que les bibliothèques
  utilisées (client S3, client ClamAV) soient compatibles ; à valider dès le premier
  squelette de l'API.
- **Tickets et compteurs en mémoire** : perdus au redémarrage de l'API et non partagés entre
  plusieurs instances ; à déplacer dans un stockage partagé si l'API est répliquée.
