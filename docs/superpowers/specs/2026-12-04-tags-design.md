# Tags des fichiers (US08)

## Intention

Un utilisateur connecté organise ses fichiers avec des tags libres : il les pose au dépôt,
les modifie ensuite depuis Mon espace, et filtre son historique par tag. Aujourd'hui le
contrat (`docs/openapi.yaml`) prévoit `tags` au dépôt, `GET /tags` et `GET /files?tag=`,
mais rien n'est construit : pas de table, le dépôt refuse `tags`
(`UploadFileRequest`, `@Null`), `FileSummary.tags` vaut toujours `[]` et le paramètre `tag`
est ignoré.

Aucune maquette ne montre les tags : la présentation suit le style existant de la carte
de dépôt et de Mon espace.

## Objectifs

- Au dépôt, un utilisateur connecté peut poser des tags (décision utilisateur, option B).
- Dans Mon espace, il voit les tags de chaque fichier et les modifie dans une fenêtre
  « Modifier les tags » (décision utilisateur, option A).
- Il filtre la liste par tag, en combinaison avec les onglets Tous / Actifs / Expiré ;
  cliquer sur un tag d'une ligne active ce filtre (décision utilisateur).
- Règles du sujet : 0 à N tags par fichier, texte libre, 30 caractères au plus, pas de
  doublon sur un même fichier, pas de suggestions, réservé aux utilisateurs connectés.

## Hors périmètre

- Suggestions ou autocomplétion de tags (exclues par le sujet).
- Renommer ou supprimer un tag pour tous les fichiers d'un coup.
- Tags visibles par le destinataire : la page de téléchargement n'affiche aucun tag.
- Filtre sur plusieurs tags à la fois.

## Anti-objectifs

- Voir ou modifier les tags d'un fichier d'un autre utilisateur (404, comme la
  suppression).
- Voir dans le filtre un tag qui n'est plus porté par aucun fichier.
- Deux entrées « Factures » et « factures » dans le filtre.

## Approches considérées (stockage)

- **A. Deux tables et un trigger de nettoyage (retenue par l'utilisateur).** `tag` et
  `fichier_tag` comme dans le MCD ; un trigger supprime les tags orphelins, y compris
  après les suppressions en cascade (fichier, compte) qui ne passent pas par
  l'application. Même principe que le trigger `objet_a_supprimer` (V3).
- **B. Deux tables, nettoyage par l'application.** Les cascades laissent des orphelins ;
  il faudrait les rattraper dans la tâche planifiée.
- **C. Colonne `tags text[]` dans `fichier`.** Écartée : contredit le MCD, et garder une
  seule écriture d'un tag par utilisateur devient compliqué.

## Règles sur un tag

Proposées dans la conversation, non contestées par l'utilisateur :

- espaces de début et de fin retirés ; un tag vide est ignoré ;
- 1 à 30 caractères après ce nettoyage, sinon refus avec message (front et serveur) ;
- la virgule est interdite dans un tag (elle valide la saisie au front) ;
- doublons repérés sans tenir compte de la casse (`lower`) : « Factures » et « factures »
  sont le même tag. Pour un utilisateur, la première écriture enregistrée est gardée ;
  un nouveau dépôt avec « FACTURES » réutilise le tag « Factures » existant ;
- au plus 20 tags par fichier, au dépôt comme à la modification ;
- doublons dans une même requête (même casse ou non) : fusionnés sans erreur ;
- longueurs contrôlées par l'application, jamais par `VARCHAR(n)` en base ;
- longueur comptée en caractères Unicode (points de code), pas en unités UTF-16, au front
  comme au serveur ; comparaison sans casse en Java avec `Locale.ROOT`, alignée sur
  `lower()` de l'index unique.

### Points techniques tranchés (choix du concepteur)

- **Liaison multipart de `tags`** : chaque valeur répétée est un tag. Le serveur lit la
  liste brute (sans conversion qui découperait « a,b » en deux tags), pour que la virgule,
  les doublons de casse et le maximum de 20 soient contrôlés sur ce que le client a
  réellement envoyé.
- **Concurrence avec le trigger** : le service récupère ou crée chaque tag par
  `INSERT … ON CONFLICT (id_utilisateur, lower(libelle)) DO UPDATE … RETURNING id_tag`,
  ajoute les nouveaux liens avant de retirer les anciens, le tout dans une transaction.
  Si un tag est supprimé par une autre requête entre-temps (violation de clé étrangère),
  l'opération est rejouée une fois. Conséquence acceptée : si une modification rend un tag
  orphelin puis qu'il est recréé, c'est la nouvelle écriture qui est gardée.

## Comportement

### Base (migration V5)

- `tag (id_tag BIGINT GENERATED ALWAYS AS IDENTITY PK, id_utilisateur BIGINT NOT NULL
  REFERENCES utilisateur ON DELETE CASCADE, libelle VARCHAR NOT NULL)`, index unique sur
  `(id_utilisateur, lower(libelle))`.
- `fichier_tag (id_fichier REFERENCES fichier ON DELETE CASCADE, id_tag REFERENCES tag
  ON DELETE CASCADE, PRIMARY KEY (id_fichier, id_tag))`, plus un index sur `id_tag`.
- Trigger après suppression dans `fichier_tag` : supprime les tags concernés qui ne sont
  plus portés par aucun fichier.
- Un fichier ne porte que des tags de son propriétaire : garanti par l'application (le
  service ne lie que des tags de l'appelant).

### API

- **`POST /api/v1/files`** : champ multipart `tags` répété (un tag par valeur). Avec
  JWT : tags nettoyés puis liés au fichier. Sans JWT et avec au moins un tag : 400 sur le
  champ `tags`, comme le contrat l'annonce déjà. Validation : 400 sur `tags` si un tag
  dépasse 30 caractères, contient une virgule, ou s'il y en a plus de 20.
  `FileCreated` n'est pas modifié.
- **`PUT /api/v1/files/{token}/tags`** (nouvelle, JWT obligatoire) : corps
  `{ "tags": [ … ] }`, remplace toute la liste du fichier (liste vide : retire tout).
  Mêmes règles. Fichier inconnu, anonyme ou d'un autre utilisateur → 404. Fonctionne pour
  un fichier expiré. Répond 200 avec le `FileSummary` du fichier à jour. Les tags retirés
  et devenus orphelins disparaissent (trigger).
- **`GET /api/v1/files?status=&tag=`** : `tags` de chaque fichier renseigné (libellés
  triés par ordre alphabétique) ; `tag` filtre sans tenir compte de la casse ; un tag
  inconnu donne `[]`.
- **`GET /api/v1/tags`** : libellés de l'utilisateur par ordre alphabétique (insensible à
  la casse) ; utilisateur sans compte → `[]`.
- Suppression d'un fichier (US05) : ses liens partent en cascade, le trigger nettoie.
- `docs/openapi.yaml` mis à jour : nouvelle route, retrait des mentions « pas encore pris
  en compte », règles (virgule, 20 tags) dans les schémas.

### Front

- **Saisie de tags** (composant partagé par la carte de dépôt et la fenêtre) : champ
  texte ; Entrée ou virgule valide le tag ; pastilles avec × pour retirer ; Retour arrière
  dans un champ vide retire la dernière pastille ; message sous le champ pour un tag trop
  long, en double ou au-delà de 20 ; pas de suggestions.
- **Carte de dépôt** : champ « Tags (optionnel) » affiché seulement si l'utilisateur est
  connecté, entre « Mot de passe » et « Expiration ». Un texte tapé mais non validé est
  ajouté comme tag au clic sur « Téléverser ».
- **Mon espace** :
  - pastilles des tags sous la seconde ligne de chaque fichier ; un clic sur une pastille
    sélectionne ce tag dans le filtre ;
  - liste « Tous les tags » à côté des onglets, remplie par `GET /tags`, rechargée après
    chaque modification ; combinée avec l'onglet ; texte de liste vide adapté
    (« Aucun fichier actif avec le tag « factures » ») ;
  - bouton « Tags » sur ordinateur (à côté de « Supprimer »), entrée « Modifier les
    tags » dans le menu « ⋮ » sur mobile ; ouvre une fenêtre « Tags de <nom> » avec la
    saisie de tags, « Annuler » et « Enregistrer » ; après enregistrement la ligne est mise
    à jour avec la réponse ; si le tag filtré a disparu de la liste, le filtre revient à
    « Tous les tags » ;
  - erreurs : 404 → la ligne disparaît avec le message existant « Ce fichier avait déjà
    été supprimé. » ; session expirée → même sortie qu'ailleurs ; autre erreur → message
    dans la fenêtre, qui reste ouverte.

```
Mes fichiers
(Tous)(Actifs●)(Expiré)   [Tous les tags ▾]
🗎 compo2.mp3          🔒 [🏷 Tags][🗑 Supprimer][Accéder →]
  2,4 Mo · envoyé le 3 déc. · expire demain
  (factures) (perso)
```

## Tests attendus

- Intégration : migration et trigger (orphelin supprimé après retrait, après suppression
  d'un fichier, après suppression d'un compte), unicité sans casse, dépôt avec tags,
  dépôt anonyme avec tags → 400, `PUT` (remplacement, 404 d'un autre, validations),
  `GET /files?tag=`, `GET /tags`.
- Front : composant de saisie, carte de dépôt connectée / anonyme, fenêtre, filtre.
- E2E desktop et mobile : dépôt avec tags → Mon espace → filtre par tag → modification
  des tags → le tag retiré disparaît du filtre.

## Choix faits sans décision explicite de l'utilisateur

- Règles de nettoyage, maximum de 20 tags, virgule interdite, fusion silencieuse des
  doublons d'une requête.
- `PUT` remplace la liste entière et répond avec `FileSummary`.
- Position du champ au dépôt ; textes « Tags (optionnel) », « Tags de <nom> »,
  « Tous les tags » ; bouton « Tags ».
- Filtre insensible à la casse ; un tag inconnu donne une liste vide.
- Liaison multipart brute, ordre « ajouter puis retirer » avec un rejeu, longueur en
  points de code, `Locale.ROOT` (voir « Points techniques tranchés »).

## Ce qui reste au choix du développeur

Découpage des composants Vue, noms des classes Java, texte exact des messages non cités,
style des pastilles (dans l'esprit des boutons orange existants).
