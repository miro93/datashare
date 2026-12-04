# DataShare — Modèle conceptuel de données (MCD)

Ce modèle couvre la base applicative `datashare` (PostgreSQL). Les comptes (email, nom,
mot de passe) sont gérés par Keycloak dans sa propre base et n'apparaissent pas ici.

## 1. Schéma

![MCD : UTILISATEUR, FICHIER, TAG](diagrams/mcd.svg)

## 2. Associations et cardinalités (notation Merise)

| Association | Entité | Cardinalité | Lecture |
|---|---|---|---|
| DÉPOSE | UTILISATEUR | 0,n | Un utilisateur dépose aucun, un ou plusieurs fichiers |
| DÉPOSE | FICHIER | 0,1 | Un fichier a un propriétaire, ou aucun s'il est déposé anonymement |
| POSSÈDE | UTILISATEUR | 0,n | Un utilisateur possède aucun, un ou plusieurs tags |
| POSSÈDE | TAG | 1,1 | Un tag appartient à un seul utilisateur |
| PORTE | FICHIER | 0,n | Un fichier porte aucun, un ou plusieurs tags |
| PORTE | TAG | 1,n | Un tag est porté par au moins un fichier |

## 3. Règles de gestion portées par le modèle

- **Identifiants** : chaque entité a un identifiant numérique généré par la base
  (`BIGINT GENERATED ALWAYS AS IDENTITY`, la syntaxe standard SQL). Ces identifiants restent
  internes et ne sont jamais exposés par l'API.
- **Lien avec Keycloak** : `id_keycloak` est unique et relie l'utilisateur à son compte.
- **Jeton unique** : `jeton` est unique et sert de seul identifiant public d'un fichier, dans
  le lien de téléchargement comme dans l'API.
- **Dépôt anonyme** : un fichier sans propriétaire n'a pas de tags (les tags sont réservés
  aux utilisateurs connectés).
- **Tags** : le libellé est unique pour un même utilisateur sans tenir compte de la casse
  (« Factures » et « FACTURES » sont le même tag, la première écriture est gardée), et un
  fichier ne porte pas deux fois le même tag. Un tag qui n'est plus porté par aucun fichier
  est supprimé par la base elle-même (trigger sur la suppression d'un lien), que le lien
  disparaisse par modification des tags, suppression du fichier ou suppression du compte.
- **Tags et propriétaire** : un fichier ne porte que des tags appartenant à son propriétaire.
- **État du lien** : il n'est pas stocké. Un fichier est « actif » tant que
  `date_expiration` est dans le futur, « expiré » ensuite.
- **Expiration d'un fichier avec propriétaire** : la purge supprime le contenu de S3 et
  renseigne `date_purge_contenu` ; la ligne reste visible dans l'historique jusqu'à sa
  suppression par l'utilisateur.
- **Expiration d'un fichier anonyme** : la purge supprime le contenu et la ligne.
- **Suppression par l'utilisateur** : supprime le contenu dans S3, la ligne et ses liens
  avec les tags ; elle est irréversible.
- **Mot de passe du fichier** : seul le hash est stocké ; son absence signifie que le
  fichier n'est pas protégé.

## 4. Données hors de ce modèle

| Donnée | Emplacement | Raison |
|---|---|---|
| Email, prénom, nom, mot de passe du compte | Keycloak | Gestion des comptes déléguée au service d'authentification |
| Contenu des fichiers et des avatars | S3 | Seule la clé de l'objet est en base |
| Tickets de téléchargement | Mémoire de l'API | Durée de vie de quelques minutes, usage unique |
| Compteurs de limitation par IP | Mémoire de l'API | Données éphémères |
