# Écran de dépôt (front US01) — plan d'implémentation

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal :** donner au front un écran de dépôt (choix du fichier, mot de passe, expiration,
progression, lien à copier) et faire refuser les fichiers vides par l'API.

**Architecture :** `HomePage.vue` garde un `<input type="file">` caché et bascule entre l'accueil
et `UploadCard.vue` (états formulaire / envoi / succès). L'envoi passe par `src/api/uploads.ts`
(`XMLHttpRequest` pour la progression, erreurs typées sur le modèle de `src/api/downloads.ts`).
Côté back, une contrainte de validation sur `UploadFileRequest.file` refuse 0 octet en 400.

**Tech Stack :** Vue 3 + Ionic 9, Vitest + Vue Test Utils, Playwright ; Spring Boot, Jakarta
Validation, MockMvc.

**Spec :** `docs/superpowers/specs/2026-12-03-upload-screen-design.md`

## Global Constraints

- Limite de taille : 1 Go = `1024 ** 3` octets (même unité que `formatSize`).
- Mot de passe facultatif ; s'il est saisi : 6 à 72 caractères. Vide = pas de mot de passe.
- Expiration : options « Une journée », « 2 jours », « 3 jours », « 4 jours », « 5 jours »,
  « 6 jours », « Une semaine » ; « Une semaine » (7) présélectionnée. Envoyée en `expiresInDays`.
- Textes exacts : titre « Ajouter un fichier » ; boutons « Changer », « Téléverser »,
  « Copier le lien » → « Lien copié » ; placeholder « Optionnel » ; labels « Mot de passe »,
  « Expiration » ; « La taille des fichiers est limitée à 1 Go » ; succès « Félicitations, ton
  fichier sera conservé chez nous pendant <durée> ! » avec <durée> = « une journée », « N jours »,
  « une semaine ».
- Erreurs serveur (copie exacte) : 413 « La taille des fichiers est limitée à 1 Go. » ; 415 « Ce
  type de fichier n'est pas autorisé. » ; 422 « Ce fichier a été bloqué par l'antivirus. » ; 503
  « L'analyse antivirus est indisponible. Réessayez dans quelques instants. » ; 429 « Trop de
  dépôts. Réessayez <délai>. » ; 401 « Votre session a expiré. Reconnectez-vous puis réessayez. » ; fichier vide (avant envoi)
  « Ce fichier est vide. » ;
  autres et réseau « Le fichier n'a pas pu être envoyé. Réessayez dans quelques instants. »
- Pas de tags (US08). Pas de bouton « déposer un autre fichier ».
- Pas de longueur fixe en base (`VARCHAR(n)` interdit) — sans objet ici, aucun changement de schéma.
- Messages de commit conventionnels (commitlint), terminés par
  `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
- Front : `bun run lint` et `bun run test:unit` doivent passer ; back : `./mvnw verify`.

## Review Focus

1. **Double clic sur « Téléverser »** → un seul envoi (bouton désactivé dès le clic). Test : Task 4.
2. **Quitter l'écran pendant l'envoi** (clic sur le logo, démontage) → la requête est annulée
   (`abort`), aucun message d'erreur ne s'affiche après coup. Test : Task 3 (abort) et Task 4 (unmount).
3. **« Changer » puis annulation du sélecteur** → le fichier précédent reste affiché. Test : Task 5.
4. **Coupure réseau en plein envoi** → message générique, formulaire conservé, barre de
   progression retirée, nouvel essai possible. Test : Task 4.
5. **JWT refusé (401) par l'API** → message de session expirée plutôt qu'un message générique.
   Test : Task 3 (statut → genre) et Task 4 (texte).

---

### Task 1 : l'API refuse un fichier vide

**Files :**
- Modify : `backend/src/main/java/io/github/miro93/datashare/dto/UploadFileRequest.java`
- Create : `backend/src/main/java/io/github/miro93/datashare/validation/NotEmptyFile.java` et
  `NotEmptyFileValidator.java` (contrainte Jakarta sur `MultipartFile`)
- Modify : `docs/openapi.yaml` (description de `FileUploadRequest.file` : « Fichier à déposer,
  non vide, 1 Go maximum »)
- Test : `backend/src/test/java/io/github/miro93/datashare/controller/FileControllerTests.java`

**Interfaces :** Produces : erreur 400 `application/problem+json`, `errors[0].field == "file"`.

- [ ] **Step 1 : test qui échoue** — `anEmptyFileIsAValidationError()` : `multipart(FILES)` avec
  un `MockMultipartFile("file", "vide.txt", "text/plain", new byte[0])` → `isBadRequest()`,
  `jsonPath("$.errors[0].field").value("file")`, `jsonPath("$.errors[0].message").value("Le fichier est vide")`,
  `verify(this.storage, never()).sendFile(any())`.
- [ ] **Step 2 :** `cd backend && ./mvnw test -Dtest=FileControllerTests#anEmptyFileIsAValidationError` → FAIL (201).
- [ ] **Step 3 :** annotation `@NotEmptyFile(message = "Le fichier est vide")` sur `file` ; le
  validateur renvoie `true` pour `null` (déjà couvert par `@NotNull`) et `file.getSize() > 0` sinon.
  Si le native image l'exige, enregistrer le validateur dans les runtime hints existants.
- [ ] **Step 4 :** relancer le test → PASS ; puis `./mvnw verify` → BUILD SUCCESS.
- [ ] **Step 5 : commit** `fix(backend): reject an empty file on upload`

### Task 2 : textes de durée et délai de nouvel essai

**Files :**
- Modify : `frontend/src/utils/format.ts`, `frontend/src/views/DownloadPage.vue` (utilise
  `retryDelay` importé, suppression de la copie locale)
- Test : `frontend/tests/unit/format.spec.ts`

**Interfaces :** Produces :
- `lifetimeOption(days: number): string` → « Une journée », « 2 jours » … « Une semaine »
- `lifetimeText(days: number): string` → « une journée », « 2 jours » … « une semaine »
- `retryDelay(seconds?: number): string` → déplacé tel quel depuis `DownloadPage.vue`
  (« plus tard », « dans une minute », « dans N minutes »)
- `MAX_UPLOAD_BYTES = 1024 ** 3`

- [ ] **Step 1 : tests** — `lifetimeOption(1) === 'Une journée'`, `lifetimeOption(3) === '3 jours'`,
  `lifetimeOption(7) === 'Une semaine'` ; `lifetimeText(1) === 'une journée'`,
  `lifetimeText(6) === '6 jours'`, `lifetimeText(7) === 'une semaine'` ;
  `retryDelay() === 'plus tard'`, `retryDelay(30) === 'dans une minute'`, `retryDelay(125) === 'dans 3 minutes'`.
- [ ] **Step 2 :** `cd frontend && bunx vitest run tests/unit/format.spec.ts` → FAIL.
- [ ] **Step 3 :** implémenter ; `DownloadPage.vue` importe `retryDelay`.
- [ ] **Step 4 :** `bunx vitest run tests/unit/format.spec.ts tests/unit/DownloadPage.spec.ts` → PASS.
- [ ] **Step 5 : commit** `refactor(frontend): share duration texts for the upload screen`

### Task 3 : client d'envoi `uploads.ts`

**Files :**
- Create : `frontend/src/api/uploads.ts`
- Test : `frontend/tests/unit/uploads.spec.ts`

**Interfaces :**
- Consumes : `config.apiUrl` (`@/config`), `getAccessToken()` (`@/auth/auth`).
- Produces :
  ```ts
  export interface FileCreated { token: string; downloadUrl: string; name: string; size: number; expiresAt: string }
  export interface UploadOptions { password?: string; expiresInDays: number }
  export type UploadErrorKind = 'too-large' | 'forbidden-type' | 'infected' | 'antivirus-down'
    | 'too-many-uploads' | 'session-expired' | 'failed';
  export class UploadError extends Error { readonly kind: UploadErrorKind; readonly retryAfterSeconds?: number }
  export interface UploadHandle { promise: Promise<FileCreated>; abort(): void }
  export function uploadFile(file: File, options: UploadOptions, onProgress: (percent: number) => void): UploadHandle;
  ```
  Promesse rejetée par un `UploadError` ; après `abort()`, elle est rejetée par une
  `DOMException` nommée `AbortError` (à ignorer par l'appelant).

- [ ] **Step 1 : tests** (faux `XMLHttpRequest` via `vi.stubGlobal`, `getAccessToken` simulé) :
  - `envoie le fichier, le mot de passe et la durée en multipart vers /files` : `open('POST', apiUrl + '/files')`,
    `FormData` avec `file`, `password`, `expiresInDays === '3'` ; pas de champ `password` si absent.
  - `joint le JWT quand l'utilisateur est connecté` / `n'envoie pas d'en-tête Authorization sinon`.
  - `remonte la progression en pourcentage entier` : `upload.onprogress({loaded: 50, total: 200, lengthComputable: true})` → `onProgress(25)`.
  - `renvoie le fichier créé sur une réponse 201`.
  - `associe chaque statut à un genre d'erreur` (table) : 413 → `too-large`, 415 → `forbidden-type`,
    422 → `infected`, 503 → `antivirus-down`, 429 + `Retry-After: 120` → `too-many-uploads` avec
    `retryAfterSeconds === 120`, 401 → `session-expired`, 400/500 → `failed`, `onerror` → `failed`.
  - `abort() annule la requête et rejette par AbortError`.
- [ ] **Step 2 :** `bunx vitest run tests/unit/uploads.spec.ts` → FAIL (module absent).
- [ ] **Step 3 :** implémenter ; le JWT est demandé (`await getAccessToken()`) avant `xhr.send`.
- [ ] **Step 4 :** relancer → PASS.
- [ ] **Step 5 : commit** `feat(frontend): send a file with upload progress (US01)`

### Task 4 : composant `UploadCard.vue`

**Files :**
- Create : `frontend/src/components/UploadCard.vue`
- Test : `frontend/tests/unit/UploadCard.spec.ts`

**Interfaces :**
- Consumes : `uploadFile`, `UploadError` (Task 3) ; `formatSize`, `lifetimeOption`,
  `lifetimeText`, `retryDelay`, `MAX_UPLOAD_BYTES` (Task 2) ; `AppCallout`.
- Produces : `<UploadCard :file="File" @change="…" />` — `change` est émis par « Changer » ;
  le parent rouvre le sélecteur. Le composant n'émet rien d'autre.

États : `form` → `sending` (barre `<progress max="100">` avec libellé « Envoi… N % ») →
`success`, retour à `form` sur erreur. Champs et boutons désactivés en `sending`. Le nom du fichier
porte `data-testid="file-name"` et `title` ; la taille `data-testid="file-size"`, en rouge si trop
gros. Le lien de succès est un `<a>` vers `downloadUrl`. « Copier le lien » appelle
`navigator.clipboard.writeText(downloadUrl)` puis affiche « Lien copié » pendant 2 s. Icônes
provisoires (les SVG existants `upload-cloud.svg` / `file-image.svg`) en attendant Figma.
Mise en page : reprendre `.ds-card` de `DownloadPage` ; sous 768 px de large, carte collée en bas
(coins supérieurs arrondis seulement).

- [ ] **Step 1 : tests** (`uploadFile` simulé) :
  - `affiche le nom et la taille du fichier`.
  - `présélectionne « Une semaine » et propose les 7 durées`.
  - `bloque un fichier de plus de 1 Go` : texte « La taille des fichiers est limitée à 1 Go », bouton désactivé.
  - `bloque un fichier vide` : `AppCallout` d'erreur « Ce fichier est vide. », bouton désactivé.
  - `refuse un mot de passe de moins de 6 ou de plus de 72 caractères` : message sous le champ, `uploadFile` non appelé.
  - `envoie sans mot de passe quand le champ est vide` : `uploadFile(file, { expiresInDays: 7 }, fn)`.
  - `n'envoie qu'une fois sur un double clic`.
  - `affiche la progression pendant l'envoi` : `onProgress(40)` → `progress.value === 40`, texte « 40 % ».
  - `affiche le lien et la durée après succès` (avec 3 jours) : « …pendant 3 jours ! », lien `downloadUrl`.
  - `copie le lien` : `writeText` appelé avec `downloadUrl`, bouton « Lien copié ».
  - `affiche le message de chaque refus du serveur et garde le formulaire` (table sur les genres,
    textes exacts des Global Constraints ; 429 avec 120 s → « Trop de dépôts. Réessayez dans 2 minutes. »).
  - `une coupure réseau retire la progression et permet de réessayer`.
  - `annule l'envoi quand le composant est démonté` : `abort` appelé, aucune alerte.
  - `émet change sur « Changer »`.
- [ ] **Step 2 :** `bunx vitest run tests/unit/UploadCard.spec.ts` → FAIL.
- [ ] **Step 3 :** implémenter.
- [ ] **Step 4 :** relancer → PASS ; `bun run lint` → OK.
- [ ] **Step 5 : commit** `feat(frontend): add the upload card (US01)`

### Task 5 : bascule sur l'accueil

**Files :**
- Modify : `frontend/src/views/HomePage.vue`
- Test : `frontend/tests/unit/HomePage.spec.ts`

**Interfaces :** Consumes : `UploadCard` (Task 4).

Le nuage devient un bouton actif « Ajouter un fichier » (retirer `disabled` et `cursor: not-allowed`)
qui appelle `input.click()` sur un `<input type="file" hidden>`. Sur `change` de l'input : si un
fichier est choisi, il remplace le fichier courant et la carte s'affiche à la place du titre et du
nuage ; si la sélection est vide, rien ne change. Réinitialiser `input.value` après lecture pour
pouvoir rechoisir le même fichier.

- [ ] **Step 1 : tests** :
  - `ouvre le sélecteur au clic sur le nuage` (espion sur `HTMLInputElement.prototype.click`).
  - `affiche la carte quand un fichier est choisi` (titre « Tu veux partager un fichier ? » absent,
    `UploadCard` présent avec le fichier).
  - `« Changer » rouvre le sélecteur ; une sélection annulée garde le fichier précédent`.
- [ ] **Step 2 :** `bunx vitest run tests/unit/HomePage.spec.ts` → FAIL.
- [ ] **Step 3 :** implémenter.
- [ ] **Step 4 :** `bun run test:unit` et `bun run lint` → PASS.
- [ ] **Step 5 : commit** `feat(frontend): open the upload card from the home page (US01)`

### Task 6 : parcours de bout en bout et plan de tests

**Files :**
- Create : `frontend/tests/e2e/upload.spec.ts`
- Modify : `TESTING.md` (lignes US01 dans « Critères d'acceptation couverts »)

Le fichier est choisi avec `page.setInputFiles` sur l'input caché (ou `waitForEvent('filechooser')`).
Contenu EICAR construit à l'exécution (concaténation de morceaux) pour ne pas versionner la chaîne.

- [ ] **Step 1 : scénarios** dans `test.describe('US01 — dépôt de fichier', …)` :
  - `un visiteur dépose un fichier puis le télécharge par le lien obtenu` : choisir
    `compte-rendu.txt`, durée « 3 jours », « Téléverser » → texte « …pendant 3 jours ! » ; aller sur
    le lien affiché → `file-name` = `compte-rendu.txt`, « Ce fichier expirera dans 3 jours. ».
  - `un fichier de plus de 1 Go est bloqué avant l'envoi` : `setInputFiles` ne peut pas créer
    1 Go ; tester via `page.evaluate` qui pose sur l'input un `File` dont `size` est redéfini
    (`Object.defineProperty`) puis déclenche `change` → message et bouton désactivé, aucune requête
    `POST /api/v1/files` (`page.on('request')`).
  - `un fichier infecté est refusé par l'antivirus` : EICAR → alerte « Ce fichier a été bloqué par l'antivirus. ».
- [ ] **Step 2 :** stack lancée (`docker compose up -d`), `cd frontend && bunx playwright test tests/e2e/upload.spec.ts` → PASS (ordinateur et mobile).
- [ ] **Step 3 :** ajouter les trois lignes US01 à `TESTING.md` (critère → nom du scénario).
- [ ] **Step 4 : commit** `test(frontend): cover the upload journey end to end (US01)`
