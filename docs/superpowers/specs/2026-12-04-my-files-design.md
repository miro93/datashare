# Mon espace : historique et suppression (US05, avec la suppression d'US06)

## Intention

Un utilisateur connecté retrouve dans son espace personnel tous les fichiers qu'il a
envoyés, avec leur état, et peut en supprimer un définitivement. Aujourd'hui, le bouton
« Mon espace » de l'en-tête est désactivé (`AppHeader.vue`) et l'API ne propose ni
`GET /api/v1/files` ni `DELETE /api/v1/files/{token}`, pourtant décrits dans
`docs/openapi.yaml`.

Le sujet range la suppression manuelle dans les règles d'US05 ; l'utilisateur a décidé de
la livrer dès maintenant. US06 n'apportera donc plus que ce qui reste éventuellement à
vérifier (sa confirmation et son filtre par défaut sont déjà couverts ici).

Référence visuelle : copie Figma de l'utilisateur, section « Mon espace » (`32:516`) —
bureau (barre latérale, « Mes fichiers », onglets, lignes avec « Supprimer » et
« Accéder »), mobile (menu ☰, panneau latéral, actions dans un menu « ⋮ »).

## Objectifs

- Un utilisateur connecté voit ses fichiers, du plus récent au plus ancien, avec pour
  chacun : nom, taille, date d'envoi, date d'expiration, état (actif ou expiré) et un
  cadenas s'il est protégé par mot de passe.
- Il filtre par onglet : Tous, Actifs, Expiré ; « Actifs » est sélectionné à l'ouverture
  (règle d'US06, décision utilisateur).
- Il ouvre un fichier actif (« Accéder ») ou en supprime un, actif ou expiré, après
  confirmation. La suppression efface le contenu stocké et les métadonnées, sans retour
  possible.
- Seul le propriétaire voit et supprime ses fichiers.
- Fonctionne sur le web et dans les apps Android/iOS (Capacitor).

## Hors périmètre

- Tags (US08) : `tags` vaut toujours `[]` ; le paramètre `tag` de `GET /files` n'est pas
  traité.
- Purge des fichiers expirés (US10) : rien ne vide encore le stockage d'un fichier expiré.
  La phrase de la maquette « il n'est plus stocké chez nous » est affichée telle quelle ;
  une issue GitHub est créée pour la purge.
- Pagination : la liste est renvoyée en entier.
- Tri et recherche.

## Anti-objectifs

- Un utilisateur qui voit ou supprime le fichier d'un autre : ce serait un échec, même si
  tout le reste marche. Un fichier d'un autre ou inconnu répond 404, jamais 403 (on ne
  révèle pas son existence).
- Un objet S3 orphelin oublié pour toujours après une suppression.

## Approches considérées (suppression côté serveur)

Existant : à chaque suppression d'une ligne `fichier` dont le contenu n'est pas purgé, le
trigger `fichier_mettre_de_cote_objet_s3` (V3) copie `cle_stockage` dans
`objet_a_supprimer`. Personne ne vide cette table aujourd'hui.

- **A. Tout passe par la file.** L'API supprime la ligne, la tâche planifiée vide la file.
  Peu de code, mais le contenu reste dans S3 jusqu'au passage suivant.
- **B. Suppression immédiate, la file en filet (retenue par l'utilisateur).** L'API
  supprime la ligne, puis, après validation de la transaction, supprime l'objet S3 et
  retire sa clé de la file. Si S3 échoue, la clé reste en file et la tâche planifiée
  réessaie. Suppression physique dès la réponse, aucun objet perdu.
- **C. S3 puis base, sans file.** Écartée : le trigger remplirait la file quand même, et
  une panne entre les deux étapes laisserait un état incohérent.

## Comportement

### API

**`GET /api/v1/files?status=active|expired|all`** (JWT obligatoire, déjà le cas par
`anyRequest().authenticated()`)

- `status` absent → `active`. Valeur inconnue → 400 (problème JSON comme ailleurs).
- Paramètre `tag` : ignoré pour l'instant (US08).
- Un fichier est **expiré** si `date_expiration <= now()` ; **actif** sinon.
- Renvoie les fichiers dont `id_utilisateur` correspond à l'utilisateur du JWT (via
  `id_keycloak`), triés par `date_envoi` décroissante (index `idx_fichier_utilisateur`).
- Un utilisateur sans ligne `utilisateur` (jamais déposé) reçoit `[]`, sans création de
  ligne.
- Chaque élément suit `FileSummary` : `token`, `name`, `size`, `uploadedAt`, `expiresAt`,
  `status`, `passwordProtected`, `tags: []`, et `downloadUrl` seulement si actif, construit
  comme dans la réponse du dépôt.

**`DELETE /api/v1/files/{token}`** (JWT obligatoire)

- Jeton mal formé, inconnu, ou fichier d'un autre utilisateur ou anonyme → 404.
- Sinon, dans une transaction : suppression de la ligne `fichier` (le trigger met la clé
  en file). Après validation : `StorageService.deleteFile(cle)` puis suppression de la
  ligne correspondante dans `objet_a_supprimer`. Un échec S3 est journalisé et n'empêche
  pas la réponse 204.
- Fonctionne aussi pour un fichier expiré.
- Tickets de téléchargement en cours pour ce fichier : le téléchargement échoue
  proprement (le fichier n'existe plus), aucune action spécifique.

**Tâche planifiée de nettoyage** : toutes les 15 minutes (propriété configurable), lit
`objet_a_supprimer`, supprime chaque objet S3 et sa ligne. Un objet déjà absent de S3
compte comme supprimé. Un échec laisse la ligne pour le passage suivant. Si plusieurs
instances de l'API tournent, la lecture verrouille les lignes (`FOR UPDATE SKIP LOCKED`).
Compatible avec l'image native GraalVM (pas de réflexion supplémentaire attendue ; à
vérifier avec l'issue #21).

`docs/openapi.yaml` est mis à jour si l'implémentation s'écarte du contrat (par exemple
la réponse 400 sur `status`).

### Front

**Accès** : bouton « Mon espace » de l'en-tête activé, route `/mon-espace`. Sur mobile
(sous 640 px), le bouton reste visible ; seul l'email reste masqué (décision
utilisateur).

**Visiteur non connecté sur `/mon-espace`** : il part vers la connexion Keycloak.
Sur le web, il revient ensuite sur `/mon-espace` (`redirectUri` de `login()`, déjà
autorisé par `https://localhost/*` dans Keycloak). Dans les apps Android/iOS, il revient
à l'accueil comme aujourd'hui (`listenForNativeRedirect`) ; une issue GitHub est créée
pour le retour sur la page d'origine côté natif (décision utilisateur).

**Mise en page (maquette)** :

- Bureau : barre latérale (logo DataShare, entrée « Mes fichiers » sélectionnée,
  « Copyright DataShare® 2025 » en bas) ; en haut à droite « Ajouter des fichiers » (vers
  l'accueil) et « Déconnexion ». `AppHeader` est réutilisé seulement s'il s'y prête,
  sinon un en-tête propre à la page.
- Mobile : menu ☰ en haut qui ouvre le panneau latéral ; actions d'un fichier dans un menu
  « ⋮ ».

```
┌──────────────┬───────────────────────────────────────────────────┐
│ DataShare    │              [Ajouter des fichiers]  ⇥ Déconnexion │
│ ▌Mes fichiers│ Mes fichiers                                       │
│              │ (Tous)(Actifs●)(Expiré)                            │
│              │ 🗎 compo2.mp3            🔒 [🗑 Supprimer][Accéder →]│
│              │   2,4 Mo · envoyé le 3 déc. · expire demain        │
│ © DataShare  │ 🗎 vacances.mp4   Ce fichier a expiré, il n'est plus│
│              │   1,1 Go · envoyé le 20 nov. · Expiré  stocké chez nous│
└──────────────┴───────────────────────────────────────────────────┘
```

**Ligne d'un fichier** (décision utilisateur : maquette complétée) :

- icône, nom (tronqué par « … »), cadenas si `passwordProtected` ;
- seconde ligne discrète : taille (`formatSize`) · « envoyé le <date> » · « expire
  aujourd'hui / demain / dans N jours » ou « Expiré » en rouge ;
- actif : « Supprimer » et « Accéder » ; « Accéder » ouvre la page de téléchargement
  `/<jeton>` dans l'application ;
- expiré : « Ce fichier a expiré, il n'est plus stocké chez nous » et « Supprimer ».

**Onglets** : chaque changement d'onglet appelle `GET /files?status=…`.

**Suppression** : confirmation (« Supprimer <nom> ? Cette action est définitive. »,
boutons Annuler / Supprimer). Après 204, la ligne disparaît de la liste. 404 → la ligne
disparaît aussi (déjà supprimée ailleurs) avec un message discret. Autre erreur → message,
la ligne reste.

**États de la page** : chargement ; liste vide (« Aucun fichier » + lien vers l'accueil
pour en déposer un, texte adapté à l'onglet) ; erreur de chargement avec « Réessayer » ;
session expirée (401) → retour à l'accueil en visiteur déconnecté, avec un message, comme
l'écran de dépôt ; jamais d'ouverture de Keycloak sans action de l'utilisateur (décision
utilisateur).

## Tests attendus

- API : tests unitaires et d'intégration (liste filtrée et triée, utilisateur sans
  fichier, isolation entre utilisateurs, 404 sur le fichier d'un autre, suppression
  effective dans S3 et en base, échec S3 → clé restée en file, tâche de nettoyage).
- Front : tests unitaires de la page, de la ligne et du formatage ; E2E Playwright
  desktop et mobile : dépôt connecté → Mon espace → Accéder → suppression confirmée.

## Choix faits sans décision explicite de l'utilisateur

- Tâche de nettoyage toutes les 15 minutes, configurable.
- Fichier d'un autre utilisateur → 404 et non 403 ; `status` inconnu → 400.
- Utilisateur jamais déposant → `[]` sans création de ligne `utilisateur`.
- Expiré = `date_expiration <= now()`.
- 404 à la suppression → la ligne disparaît avec un message discret.
- Texte de la confirmation et de la liste vide.

## Ce qui reste au choix du développeur

Découpage des composants Vue, nom des classes Java, texte exact des messages non cités,
format exact des dates (français, `Intl`).
