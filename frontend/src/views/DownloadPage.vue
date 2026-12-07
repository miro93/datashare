<template>
  <ion-page>
    <ion-content :fullscreen="true" class="ds-download">
      <div class="ds-page">
        <AppHeader />

        <main class="ds-main">
          <section class="ds-card">
            <h1 class="ds-card__title">Télécharger un fichier</h1>

            <p v-if="view === 'loading'" class="ds-loading" role="status">Chargement…</p>

            <AppCallout v-else-if="view === 'expired'" tone="error" role="alert">
              Ce fichier n'est plus disponible en téléchargement car il a expiré.
            </AppCallout>
            <AppCallout v-else-if="view === 'unknown'" tone="error" role="alert">
              Ce lien de téléchargement n'existe pas.
            </AppCallout>
            <AppCallout v-else-if="view === 'failed'" tone="error" role="alert">
              Le fichier n'a pas pu être chargé. Réessayez dans quelques instants.
            </AppCallout>

            <form v-else-if="info" class="ds-form" novalidate @submit.prevent="download">
              <div class="ds-details">
                <div class="ds-file">
                  <img :src="fileImage" alt="" width="24" height="24" />
                  <div class="ds-file__text">
                    <p class="ds-file__name" data-testid="file-name" :title="info.name">{{ info.name }}</p>
                    <p class="ds-file__size" data-testid="file-size">{{ formatSize(info.size) }}</p>
                  </div>
                </div>

                <AppCallout :tone="expiry.tone">{{ expiry.text }}</AppCallout>

                <div v-if="info.passwordProtected" class="ds-field">
                  <label for="download-password">Mot de passe</label>
                  <input
                    id="download-password"
                    v-model="password"
                    type="password"
                    autocomplete="off"
                    placeholder="Saisissez le mot de passe..."
                    :aria-invalid="passwordError ? 'true' : undefined"
                    :aria-describedby="passwordError ? 'download-password-error' : undefined"
                    @input="passwordError = ''"
                  />
                  <p v-if="passwordError" id="download-password-error" class="ds-field__error" role="alert">
                    {{ passwordError }}
                  </p>
                </div>
              </div>

              <p v-if="submitError" class="ds-field__error" role="alert">{{ submitError }}</p>

              <button type="submit" class="ds-download-btn ds-focusable" :disabled="!canSubmit">
                <img :src="canSubmit ? downloadCloud : downloadCloudDisabled" alt="" width="16" height="16" />
                Télécharger
              </button>
            </form>
          </section>
        </main>

        <AppFooter />
      </div>
    </ion-content>
  </ion-page>
</template>

<script setup lang="ts">
import { IonContent, IonPage, onIonViewWillEnter, onIonViewWillLeave } from '@ionic/vue';
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { useRoute } from 'vue-router';

import {
  DownloadError,
  fetchDownloadInfo,
  requestDownloadUrl,
  startDownload,
  type DownloadInfo,
} from '@/api/downloads';
import downloadCloudDisabled from '@/assets/download-cloud-disabled.svg';
import downloadCloud from '@/assets/download-cloud.svg';
import fileImage from '@/assets/file-image.svg';
import AppCallout from '@/components/AppCallout.vue';
import AppFooter from '@/components/AppFooter.vue';
import AppHeader from '@/components/AppHeader.vue';
import { hideFromSearchEngines, showToSearchEngines } from '@/utils/noindex';
import { expiryNotice, formatSize, retryDelay } from '@/utils/format';

/** Même règle que l'API (docs/openapi.yaml) : un mot de passe de fichier a au moins 6 caractères. */
const PASSWORD_MIN_LENGTH = 6;

const token = String(useRoute().params.token);

const view = ref<'loading' | 'ready' | 'expired' | 'unknown' | 'failed'>('loading');
const info = ref<DownloadInfo | null>(null);
const password = ref('');
const passwordError = ref('');
const submitError = ref('');
const submitting = ref(false);

const expiry = computed(() => expiryNotice(info.value?.expiresAt ?? ''));
const canSubmit = computed(() => !submitting.value && (!info.value?.passwordProtected || password.value.length > 0));

/** Un lien expiré ou inconnu remplace tout l'écran ; les autres erreurs restent dans le formulaire. */
function showLinkError(error: unknown): boolean {
  if (!(error instanceof DownloadError) || (error.kind !== 'expired' && error.kind !== 'unknown')) return false;
  view.value = error.kind;
  return true;
}

// Un lien de téléchargement est privé : la page ne doit pas être indexée.
onMounted(hideFromSearchEngines);
onIonViewWillEnter(hideFromSearchEngines);
onIonViewWillLeave(showToSearchEngines);
onBeforeUnmount(showToSearchEngines);

onMounted(async () => {
  try {
    info.value = await fetchDownloadInfo(token);
    view.value = 'ready';
  } catch (error) {
    if (!showLinkError(error)) view.value = 'failed';
  }
});

async function download(): Promise<void> {
  if (!info.value || !canSubmit.value) return;
  passwordError.value = '';
  submitError.value = '';
  if (info.value.passwordProtected && password.value.length < PASSWORD_MIN_LENGTH) {
    passwordError.value = `Le mot de passe contient au moins ${PASSWORD_MIN_LENGTH} caractères.`;
    return;
  }

  submitting.value = true;
  try {
    startDownload(await requestDownloadUrl(token, info.value.passwordProtected ? password.value : undefined));
  } catch (error) {
    if (showLinkError(error)) return;
    const kind = error instanceof DownloadError ? error.kind : 'failed';
    if (kind === 'wrong-password') {
      passwordError.value = 'Mot de passe incorrect.';
    } else if (kind === 'too-many-attempts') {
      submitError.value = `Trop de mots de passe incorrects. Réessayez ${retryDelay((error as DownloadError).retryAfterSeconds)}.`;
    } else {
      submitError.value = "Le téléchargement n'a pas pu démarrer. Réessayez dans quelques instants.";
    }
  } finally {
    submitting.value = false;
  }
}
</script>

<style scoped>
.ds-download {
  --background: var(--ds-gradient);
}

.ds-page {
  display: flex;
  flex-direction: column;
  min-height: 100%;
}

.ds-main {
  flex: 1 0 auto;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 24px;
}

.ds-card {
  display: flex;
  flex-direction: column;
  gap: 24px;
  width: 100%;
  max-width: 640px;
  padding: 24px;
  background: #fff;
  border-radius: 16px;
  box-shadow: 0 0 12px rgba(0, 0, 0, 0.25);
}

.ds-card__title {
  margin: 0;
  font-size: 28px;
  font-weight: 700;
  line-height: 40px;
  text-align: center;
  color: var(--ds-black);
}

.ds-loading {
  margin: 0;
  text-align: center;
}

.ds-form {
  display: flex;
  flex-direction: column;
  gap: 24px;
}

.ds-details {
  display: flex;
  flex-direction: column;
  gap: 16px;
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

.ds-field {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.ds-field label {
  line-height: 1.4;
  color: var(--ds-ink);
}

.ds-field input {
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

.ds-field input:focus-visible {
  outline: 2px solid var(--ds-night);
  outline-offset: 2px;
}

.ds-field__error {
  margin: 0;
  font-size: 14px;
  line-height: 1.4;
  color: #900b09;
}

.ds-download-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  width: 100%;
  padding: 12px;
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

.ds-download-btn img {
  flex: none;
  display: block;
}

.ds-download-btn:disabled {
  color: #aea49b;
  background: rgba(183, 167, 156, 0.2);
  border-color: rgba(183, 167, 156, 0.2);
  cursor: not-allowed;
}
</style>
