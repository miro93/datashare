<template>
  <ion-page>
    <MyFilesLayout>
      <h1 class="ds-title">Mes fichiers</h1>

      <div class="ds-tabs" role="group" aria-label="Filtrer les fichiers" data-testid="tabs">
        <button
          v-for="tab in TABS"
          :key="tab.status"
          type="button"
          class="ds-tabs__tab ds-focusable"
          :aria-pressed="status === tab.status ? 'true' : 'false'"
          @click="choose(tab.status)"
        >
          {{ tab.label }}
        </button>
      </div>

      <AppCallout v-if="notice" :tone="notice.tone" :role="notice.tone === 'error' ? 'alert' : 'status'">
        {{ notice.text }}
      </AppCallout>

      <p v-if="loading" class="ds-state" role="status">Chargement…</p>

      <div v-else-if="loadError" class="ds-failure">
        <AppCallout tone="error" role="alert">Impossible de charger vos fichiers.</AppCallout>
        <button type="button" class="ds-retry ds-focusable" data-testid="retry" @click="load">Réessayer</button>
      </div>

      <div v-else-if="files.length === 0" class="ds-empty" data-testid="empty">
        <p class="ds-state">{{ EMPTY_TEXT[status] }}</p>
        <router-link to="/" class="ds-empty__link ds-focusable">Déposer un fichier</router-link>
      </div>

      <ul v-else class="ds-list">
        <MyFileRow v-for="file in files" :key="file.token" :file="file" @delete="remove(file)" />
      </ul>
    </MyFilesLayout>
  </ion-page>
</template>

<script setup lang="ts">
import { IonPage, onIonViewWillEnter } from '@ionic/vue';
import { ref, watch } from 'vue';
import { useRouter } from 'vue-router';

import { deleteFile, listFiles, MyFilesError, type FileStatusFilter, type FileSummary } from '@/api/myFiles';
import { forgetSession, useAuth } from '@/auth/auth';
import AppCallout from '@/components/AppCallout.vue';
import MyFileRow from '@/components/MyFileRow.vue';
import MyFilesLayout from '@/components/MyFilesLayout.vue';

const TABS: { status: FileStatusFilter; label: string }[] = [
  { status: 'all', label: 'Tous' },
  { status: 'active', label: 'Actifs' },
  { status: 'expired', label: 'Expiré' },
];

const EMPTY_TEXT: Record<FileStatusFilter, string> = {
  all: 'Aucun fichier',
  active: 'Aucun fichier actif',
  expired: 'Aucun fichier expiré',
};

const router = useRouter();
const { state: auth } = useAuth();

const status = ref<FileStatusFilter>('active');
const files = ref<FileSummary[]>([]);
const loading = ref(false);
const loadError = ref(false);
const notice = ref<{ tone: 'info' | 'error'; text: string } | null>(null);

/** Numéro du dernier chargement : la réponse d'un onglet quitté entre-temps est ignorée. */
let lastLoad = 0;

const kindOf = (error: unknown) => (error instanceof MyFilesError ? error.kind : 'failed');

/** Vrai pendant le départ pour session expirée : c'est lui qui choisit la page d'arrivée. */
let leavingExpiredSession = false;

/** Session refusée par l'API : retour à l'accueil en visiteur, avec un message, sans ouvrir Keycloak. */
async function leaveExpiredSession(): Promise<void> {
  leavingExpiredSession = true;
  try {
    await forgetSession();
    await router.replace({ path: '/', query: { session: 'expired' } });
  } finally {
    leavingExpiredSession = false;
  }
}

// Déconnexion sans changement de page (app native) ou jeton perdu : la liste ne doit pas rester
// affichée. Ionic garde la page en mémoire : on ne réagit que si elle est la page courante.
watch(
  () => auth.authenticated,
  (authenticated) => {
    if (authenticated || leavingExpiredSession) return;
    if (router.currentRoute.value.name !== 'MyFiles') return;
    void router.replace('/');
  },
);

async function load(): Promise<void> {
  const current = ++lastLoad;
  loading.value = true;
  loadError.value = false;
  notice.value = null;
  try {
    const result = await listFiles(status.value);
    if (current !== lastLoad) return;
    files.value = result;
  } catch (error) {
    if (current !== lastLoad) return;
    if (kindOf(error) === 'session-expired') {
      await leaveExpiredSession();
      return;
    }
    loadError.value = true;
  } finally {
    if (current === lastLoad) loading.value = false;
  }
}

function choose(next: FileStatusFilter): void {
  if (next === status.value) return;
  status.value = next;
  notice.value = null;
  void load();
}

function drop(file: FileSummary): void {
  files.value = files.value.filter((f) => f.token !== file.token);
}

async function remove(file: FileSummary): Promise<void> {
  notice.value = null;
  try {
    await deleteFile(file.token);
    drop(file);
  } catch (error) {
    switch (kindOf(error)) {
      case 'session-expired':
        return leaveExpiredSession();
      case 'unknown':
        // Déjà supprimé ailleurs (autre appareil, autre onglet) : la ligne n'a plus lieu d'être.
        drop(file);
        notice.value = { tone: 'info', text: 'Ce fichier avait déjà été supprimé.' };
        break;
      default:
        notice.value = {
          tone: 'error',
          text: "Le fichier n'a pas pu être supprimé. Réessayez dans quelques instants.",
        };
    }
  }
}

// Ionic garde la page en mémoire : la liste est rechargée à chaque retour sur la page.
onIonViewWillEnter(() => void load());
</script>

<style scoped>
.ds-title {
  margin: 0;
  font-size: 24px;
  font-weight: 700;
  line-height: 32px;
  color: var(--ds-black);
}

.ds-tabs {
  display: inline-flex;
  align-self: flex-start;
  overflow: hidden;
  background: #fff3eb;
  border: 1px solid #f3d6c6;
  border-radius: 8px;
}

.ds-tabs__tab {
  padding: 6px 16px;
  font: inherit;
  font-size: 13px;
  line-height: 16px;
  color: var(--ds-ink);
  background: none;
  border: 0;
  cursor: pointer;
}

.ds-tabs__tab[aria-pressed='true'] {
  color: #fff;
  background: #e3746a;
}

.ds-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin: 0;
  padding: 0;
}

.ds-state {
  margin: 0;
  color: #5f5a56;
}

.ds-failure,
.ds-empty {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 12px;
}

.ds-retry,
.ds-empty__link {
  padding: 8px 12px;
  font: inherit;
  font-size: 14px;
  line-height: 16px;
  color: #ba681f;
  text-decoration: none;
  background: rgba(255, 129, 45, 0.06);
  border: 1px solid rgba(205, 94, 20, 0.5);
  border-radius: 6px;
  cursor: pointer;
}

/* Mobile : les onglets occupent toute la largeur (maquette). */
@media (max-width: 640px) {
  .ds-tabs {
    display: flex;
    align-self: stretch;
  }

  .ds-tabs__tab {
    flex: 1 0 0;
  }
}
</style>
