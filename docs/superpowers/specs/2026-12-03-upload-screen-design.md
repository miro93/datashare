# Écran de dépôt de fichier (front US01, avec US07, US09, US10)

## Intention

L'API de dépôt (`POST /api/v1/files`) existe, mais le front n'a aucun écran pour s'en servir :
le nuage de l'accueil est désactivé. Cet écran ferme l'US01 côté front, donne une interface
aux options déjà gérées par l'API (mot de passe, durée d'expiration) et permet de tester le
parcours complet dépôt → téléchargement.

Référence visuelle : copie Figma de l'utilisateur, section « Téléversement » (`32:515`) —
formulaire (`10:171`, mobile `2:79`), fichier trop gros (`5:292`), succès (`15:279`, mobile `5:232`).

## Objectifs

- Un visiteur, connecté ou non, choisit un fichier, règle mot de passe et expiration,
  téléverse et copie le lien de téléchargement.
- Fonctionne sur le web et dans les apps Android/iOS (Capacitor).

## Hors périmètre

- Tags (US08) : l'API les refuse encore.
- Historique et suppression (US05, US06).
- Bouton « déposer un autre fichier » après un succès : on revient à l'accueil par le logo
  (décision utilisateur).

## Approches considérées

- **A. Sur la page d'accueil (retenue par l'utilisateur).** Un composant `UploadCard.vue`
  remplace titre et nuage dès qu'un fichier est choisi ; l'adresse reste `/`. Sur mobile,
  la carte est collée en bas de l'écran par le CSS. Le plus fidèle aux maquettes, même
  découpage que `DownloadPage`, le plus simple à tester.
- **B. Fenêtre Ionic (`ion-modal`).** Tiroir mobile et focus fournis, mais ajoute un fond
  assombri que la maquette bureau ne montre pas, et se ferme d'un geste en plein envoi.
- **C. Page à part (`/deposer`).** Écartée : le fichier ne passe pas par l'adresse, il
  faudrait un état partagé, et un rechargement afficherait une page vide.

Dans tous les cas, un rechargement perd le fichier choisi (le navigateur ne le conserve pas).

## Comportement

1. **Choix du fichier** : le nuage de l'accueil devient actif et ouvre le sélecteur de
   fichiers du système (`<input type="file">` caché).
2. **Carte « Ajouter un fichier »** : icône, nom du fichier (tronqué par « … »), taille
   (`formatSize`), bouton « Changer » (rouvre le sélecteur), champ « Mot de passe »
   (placeholder « Optionnel »), liste « Expiration » et bouton « Téléverser ».
3. **Expiration** (décision utilisateur) : 7 choix, « Une journée », « 2 jours » … « 6 jours »,
   « Une semaine » ; « Une semaine » présélectionnée, comme le défaut de l'API.
4. **Contrôles avant l'envoi** :
   - fichier de plus de 1 Go : taille en rouge, « La taille des fichiers est limitée à 1 Go »,
     bouton grisé (maquette `5:292`) ;
   - fichier vide : message d'erreur, bouton grisé (proposition) ;
   - mot de passe saisi de moins de 6 ou de plus de 72 caractères : message sous le champ.
     Un champ vide signifie « pas de mot de passe ».
5. **Pendant l'envoi** (décision utilisateur) : barre de progression en %, champs et boutons
   désactivés. L'envoi passe par `XMLHttpRequest`, seul moyen d'obtenir la progression de
   l'envoi (`fetch` ne la donne pas). Le JWT est joint (`Authorization: Bearer`) si
   `getAccessToken()` en renvoie un ; sinon le dépôt est anonyme.
6. **Succès** : nom et taille du fichier, « Félicitations, ton fichier sera conservé chez nous
   pendant <durée> ! » (« une journée », « 3 jours », « une semaine »…), le lien
   `downloadUrl` renvoyé par l'API, bouton « Copier le lien » qui affiche brièvement
   « Lien copié ».
7. **Refus du serveur** : message rouge dans la carte (`AppCallout`), formulaire conservé pour
   réessayer :
   - 413 : « La taille des fichiers est limitée à 1 Go. »
   - 415 : « Ce type de fichier n'est pas autorisé. »
   - 422 : « Ce fichier a été bloqué par l'antivirus. »
   - 503 : « L'analyse antivirus est indisponible. Réessayez dans quelques instants. »
   - 429 : « Trop de dépôts. Réessayez dans N minutes. » (en-tête `Retry-After`, déjà exposé
     par le CORS)
   - 400, réseau, autres : message générique.

## Découpage proposé (laissé au constructeur)

- `src/api/uploads.ts` : envoi multipart par XHR avec rappel de progression, erreurs typées
  (`UploadError`, sur le modèle de `DownloadError`).
- `src/components/UploadCard.vue` : états formulaire / envoi / succès.
- `src/views/HomePage.vue` : sélecteur caché, bascule accueil ↔ carte.
- Textes de durée dans `src/utils/format.ts`.

## Alignement du back : fichier vide

L'API accepte aujourd'hui un fichier vide (aucun contrôle dans `UploadFileService`). Décision
utilisateur : l'aligner dans la même branche. Un fichier de 0 octet est refusé en 400
(problème de validation, comme les autres champs du formulaire) avant tout appel au stockage
ou à l'antivirus ; `docs/openapi.yaml` le mentionne ; test back associé.

## Tests

- Vitest : `uploads.ts` (progression, statuts → erreurs, JWT joint ou non), `UploadCard`
  (validations, états, texte de durée, copie), `HomePage` (bascule).
- E2E, consignés dans `TESTING.md` : dépôt puis téléchargement par le lien obtenu ; fichier de
  plus de 1 Go bloqué avant l'envoi ; fichier EICAR refusé par l'antivirus.

## Icônes

Icônes de la maquette (copie, bouton grisé) en attente du quota Figma : icônes provisoires
d'abord, remplacées ensuite.
