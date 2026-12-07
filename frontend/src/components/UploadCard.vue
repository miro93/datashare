<template>
  <section class="ds-card">
    <h1 class="ds-card__title">Ajouter un fichier</h1>

    <div class="ds-file-block">
      <div class="ds-file">
        <img :src="fileImage" alt="" width="24" height="24" />
        <div class="ds-file__text">
          <p class="ds-file__name" data-testid="file-name" :title="file.name">{{ file.name }}</p>
          <p class="ds-file__size" :class="{ 'ds-file__size--error': tooLarge }" data-testid="file-size">
            {{ formatSize(file.size) }}
          </p>
        </div>
        <button
          v-if="!created"
          type="button"
          class="ds-change ds-focusable"
          data-testid="change-file"
          :disabled="sending"
          @click="emit('change')"
        >
          Changer
        </button>
      </div>
      <p v-if="tooLarge" class="ds-field__error ds-file__limit">La taille des fichiers est limitée à 1 Go</p>
    </div>

    <template v-if="created">
      <p class="ds-success">Félicitations, ton fichier sera conservé chez nous pendant {{ lifetimeText(days) }} !</p>
      <a class="ds-link" :href="created.downloadUrl" target="_blank" rel="noopener">{{ created.downloadUrl }}</a>
      <AppCallout v-if="copyError" tone="error" role="alert">{{ copyError }}</AppCallout>
      <button type="button" class="ds-action ds-focusable" data-testid="copy-link" @click="copyLink">
        <ion-icon :icon="copyOutline" aria-hidden="true" />
        {{ copied ? 'Lien copié' : 'Copier le lien' }}
      </button>
    </template>

    <form v-else class="ds-form" novalidate @submit.prevent="send">
      <AppCallout v-if="empty" tone="error" role="alert">Ce fichier est vide.</AppCallout>

      <div class="ds-field">
        <label for="upload-password">Mot de passe</label>
        <input
          id="upload-password"
          v-model="password"
          type="password"
          autocomplete="new-password"
          placeholder="Optionnel"
          :disabled="sending"
          :aria-invalid="passwordError ? 'true' : undefined"
          :aria-describedby="passwordError ? 'upload-password-error' : undefined"
          @input="passwordError = ''"
        />
        <p v-if="passwordError" id="upload-password-error" class="ds-field__error">{{ passwordError }}</p>
      </div>

      <TagInput
        v-if="authState.authenticated"
        ref="tagInput"
        v-model="tags"
        label="Tags (optionnel)"
        :disabled="sending"
      />

      <div class="ds-field">
        <label for="upload-expiration">Expiration</label>
        <select id="upload-expiration" v-model.number="days" :disabled="sending">
          <option v-for="n in 7" :key="n" :value="n">{{ lifetimeOption(n) }}</option>
        </select>
      </div>

      <div v-if="sending" class="ds-progress">
        <!-- À 100 %, le serveur enregistre et analyse le fichier : barre sans pourcentage. -->
        <progress v-if="scanning" aria-label="Analyse du fichier" />
        <progress v-else :value="percent" max="100" aria-label="Progression de l'envoi">{{ percent }} %</progress>
        <span aria-hidden="true">{{ scanning ? 'Analyse du fichier…' : `Envoi… ${percent} %` }}</span>
      </div>

      <AppCallout v-if="submitError" tone="error" role="alert">{{ submitError }}</AppCallout>

      <button type="submit" class="ds-action ds-focusable" :disabled="!canSubmit">
        <ion-icon :src="uploadCloudButton" aria-hidden="true" />
        Téléverser
      </button>
    </form>
  </section>
</template>

<script setup lang="ts">
import { Clipboard } from '@capacitor/clipboard';
import { Capacitor } from '@capacitor/core';
import { IonIcon } from '@ionic/vue';
// Icône provisoire (Ionicons) : l'export Figma reste à faire, voir l'issue #19.
import { copyOutline } from 'ionicons/icons';
import { computed, onBeforeUnmount, ref, useTemplateRef, watch } from 'vue';

import { UploadError, uploadFile, type FileCreated, type UploadHandle } from '@/api/uploads';
import fileImage from '@/assets/file-image.svg';
import uploadCloudButton from '@/assets/upload-cloud-button.svg';
import { useAuth } from '@/auth/auth';
import AppCallout from '@/components/AppCallout.vue';
import TagInput from '@/components/TagInput.vue';
import { formatSize, lifetimeOption, lifetimeText, MAX_UPLOAD_BYTES, retryDelay } from '@/utils/format';

/** Mêmes bornes que l'API (docs/openapi.yaml) ; au-delà de 72, BCrypt ignore la fin. */
const PASSWORD_MIN_LENGTH = 6;
const PASSWORD_MAX_LENGTH = 72;
const COPIED_DELAY_MS = 2000;

const props = defineProps<{ file: File }>();
const emit = defineEmits<{ change: [] }>();

const { state: authState } = useAuth();
const tags = ref<string[]>([]);
const tagInput = useTemplateRef<InstanceType<typeof TagInput>>('tagInput');
const password = ref('');
const passwordError = ref('');
const days = ref(7);
const sending = ref(false);
const percent = ref(0);
const submitError = ref('');
const created = ref<FileCreated | null>(null);
const copied = ref(false);
const copyError = ref('');

let upload: UploadHandle | null = null;
let copiedTimer: ReturnType<typeof setTimeout> | undefined;

const tooLarge = computed(() => props.file.size > MAX_UPLOAD_BYTES);
const empty = computed(() => props.file.size === 0);
const canSubmit = computed(() => !sending.value && !tooLarge.value && !empty.value);
const scanning = computed(() => sending.value && percent.value >= 100);

watch(
  () => props.file,
  () => {
    submitError.value = '';
    passwordError.value = '';
  },
);

/** Pendant un envoi, le navigateur demande confirmation avant de quitter ou recharger la page. */
function confirmLeave(event: BeforeUnloadEvent): void {
  event.preventDefault();
}

watch(sending, (active) => {
  if (active) window.addEventListener('beforeunload', confirmLeave);
  else window.removeEventListener('beforeunload', confirmLeave);
});

function messageOf(error: UploadError): string {
  switch (error.kind) {
    case 'too-large':
      return 'La taille des fichiers est limitée à 1 Go.';
    case 'forbidden-type':
      return "Ce type de fichier n'est pas autorisé.";
    case 'infected':
      return "Ce fichier a été bloqué par l'antivirus.";
    case 'antivirus-down':
      return "L'analyse antivirus est indisponible. Réessayez dans quelques instants.";
    case 'too-many-uploads':
      return `Trop de dépôts. Réessayez ${retryDelay(error.retryAfterSeconds)}.`;
    case 'session-expired':
      return 'Votre session a expiré. Reconnectez-vous puis réessayez.';
    default:
      return "Le fichier n'a pas pu être envoyé. Réessayez dans quelques instants.";
  }
}

async function send(): Promise<void> {
  if (!canSubmit.value) return;
  submitError.value = '';
  const length = password.value.length;
  if (length > 0 && (length < PASSWORD_MIN_LENGTH || length > PASSWORD_MAX_LENGTH)) {
    passwordError.value = `Le mot de passe doit contenir entre ${PASSWORD_MIN_LENGTH} et ${PASSWORD_MAX_LENGTH} caractères.`;
    return;
  }

  // Les tags sont réservés aux utilisateurs connectés ; le texte tapé mais non validé compte.
  const withTags = authState.authenticated;
  if (withTags && tagInput.value?.commitPending() === false) return;

  sending.value = true;
  percent.value = 0;
  const options = {
    ...(length > 0 ? { password: password.value } : {}),
    expiresInDays: days.value,
    ...(withTags ? { tags: tags.value } : {}),
  };
  upload = uploadFile(props.file, options, (value) => (percent.value = value));
  try {
    created.value = await upload.promise;
  } catch (error) {
    if (error instanceof DOMException && error.name === 'AbortError') return;
    submitError.value = messageOf(error instanceof UploadError ? error : new UploadError('failed'));
  } finally {
    upload = null;
    sending.value = false;
  }
}

async function copyLink(): Promise<void> {
  if (!created.value) return;
  copyError.value = '';
  try {
    // Apps natives : presse-papiers du système, que certaines WebView refusent à navigator.clipboard.
    // Web : navigator.clipboard, absent hors contexte sécurisé (d'où le message de secours).
    if (Capacitor.isNativePlatform()) await Clipboard.write({ string: created.value.downloadUrl });
    else await navigator.clipboard.writeText(created.value.downloadUrl);
  } catch {
    copyError.value = 'Copie impossible : sélectionnez le lien pour le copier.';
    return;
  }
  copied.value = true;
  clearTimeout(copiedTimer);
  copiedTimer = setTimeout(() => (copied.value = false), COPIED_DELAY_MS);
}

onBeforeUnmount(() => {
  window.removeEventListener('beforeunload', confirmLeave);
  upload?.abort();
  clearTimeout(copiedTimer);
});
</script>

<style scoped>
.ds-card {
  display: flex;
  flex-direction: column;
  gap: 24px;
  width: 100%;
  max-width: 544px;
  padding: 24px 32px;
  background: #fff;
  border-radius: 16px;
  box-shadow: 0 0 12px rgba(0, 0, 0, 0.25);
}

/* Mobile : la carte monte depuis le bas de l'écran (maquettes iPhone). */
@media (max-width: 767px) {
  .ds-card {
    max-width: none;
    padding: 24px;
    border-radius: 16px 16px 0 0;
  }
}

.ds-card__title {
  margin: 0;
  font-size: 28px;
  font-weight: 700;
  line-height: 40px;
  text-align: center;
  color: var(--ds-black);
}

.ds-file-block {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.ds-file {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 8px;
}

.ds-file img {
  flex: none;
  display: block;
}

.ds-file__text {
  flex: 1 0 0;
  min-width: 1px;
  color: var(--ds-black);
}

.ds-file__name {
  margin: 0;
  overflow: hidden;
  font-family: var(--ds-font-footer);
  font-size: 16px;
  line-height: 24px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ds-file__size {
  margin: 0;
  font-size: 14px;
  line-height: 16px;
}

.ds-file__size--error,
.ds-file__limit {
  color: #ec221f;
}

.ds-file__limit {
  padding: 0 8px;
}

.ds-change {
  flex: none;
  padding: 8px 12px;
  font: inherit;
  font-size: 16px;
  line-height: 16px;
  color: #a45c1b;
  background: #fff;
  border: 1px solid rgba(205, 94, 20, 0.5);
  border-radius: 8px;
  cursor: pointer;
}

.ds-form {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.ds-field {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.ds-field label {
  line-height: 1.4;
  color: var(--ds-ink);
}

.ds-field input,
.ds-field select {
  width: 100%;
  padding: 12px 16px;
  font: inherit;
  line-height: 16px;
  color: var(--ds-ink);
  background: #fff;
  border: 1px solid #d9d9d9;
  border-radius: 8px;
}

.ds-field input::placeholder {
  color: #b3b3b3;
  opacity: 1;
}

.ds-field input[aria-invalid='true'] {
  border-color: #900b09;
}

.ds-field input:focus-visible,
.ds-field select:focus-visible {
  outline: 2px solid var(--ds-night);
  outline-offset: 2px;
}

.ds-field__error {
  margin: 0;
  font-size: 14px;
  line-height: 1.4;
  color: #900b09;
}

.ds-progress {
  display: flex;
  align-items: center;
  gap: 12px;
  font-size: 14px;
  color: var(--ds-ink);
}

.ds-progress progress {
  flex: 1 0 0;
  height: 8px;
  accent-color: #a45c1b;
}

.ds-success {
  margin: 0;
  line-height: 1.5;
  color: var(--ds-black);
}

.ds-link {
  display: block;
  overflow: hidden;
  padding: 8px 16px;
  line-height: 24px;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: #a45c1b;
  background: #f3f3f3;
  border-radius: 8px;
}

.ds-action {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  align-self: center;
  padding: 12px 16px;
  font: inherit;
  font-size: 16px;
  line-height: 16px;
  white-space: nowrap;
  color: #a45c1b;
  background: rgba(255, 129, 45, 0.13);
  border: 1px solid rgba(205, 94, 20, 0.5);
  border-radius: 8px;
  cursor: pointer;
}

@media (max-width: 767px) {
  .ds-action {
    align-self: stretch;
  }
}

.ds-action ion-icon {
  flex: none;
  font-size: 16px;
}

.ds-action:disabled,
.ds-change:disabled {
  color: #aea49b;
  background: rgba(183, 167, 156, 0.2);
  border-color: rgba(183, 167, 156, 0.2);
  cursor: not-allowed;
}
</style>
