<template>
  <ion-page>
    <MyFilesLayout>
      <h1 class="ds-title">Mes fichiers</h1>

      <div class="ds-filters">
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

        <label class="ds-visually-hidden" :for="tagFilterId">Filtrer par tag</label>
        <select :id="tagFilterId" v-model="tag" class="ds-tag-filter ds-focusable" @change="chooseTag">
          <option value="">Tous les tags</option>
          <option v-for="label in tagLabels" :key="label" :value="label">{{ label }}</option>
        </select>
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
        <p class="ds-state">{{ emptyText }}</p>
        <router-link to="/" class="ds-empty__link ds-focusable">Déposer un fichier</router-link>
      </div>

      <ul v-else class="ds-list">
        <MyFileRow
          v-for="file in files"
          :key="file.token"
          :file="file"
          @delete="remove(file)"
          @select-tag="selectTag"
          @edit-tags="editTags(file)"
        />
      </ul>
    </MyFilesLayout>
  </ion-page>
</template>

<script setup lang="ts">
import { IonPage, modalController, onIonViewWillEnter } from '@ionic/vue';
import { computed, ref, useId, watch } from 'vue';
import { useRouter } from 'vue-router';

import { deleteFile, listFiles, listTags, MyFilesError, type FileStatusFilter, type FileSummary } from '@/api/myFiles';
import { forgetSession, useAuth } from '@/auth/auth';
import AppCallout from '@/components/AppCallout.vue';
import MyFileRow from '@/components/MyFileRow.vue';
import MyFilesLayout from '@/components/MyFilesLayout.vue';
import TagsEditor from '@/components/TagsEditor.vue';
import { lowerCase } from '@/utils/tags';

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
/** Tag filtré ; chaîne vide pour « Tous les tags ». */
const tag = ref('');
const tagLabels = ref<string[]>([]);
const tagFilterId = useId();
const files = ref<FileSummary[]>([]);
const loading = ref(false);
const loadError = ref(false);
const notice = ref<{ tone: 'info' | 'error'; text: string } | null>(null);

const emptyText = computed(() =>
  tag.value ? `${EMPTY_TEXT[status.value]} avec le tag « ${tag.value} »` : EMPTY_TEXT[status.value],
);

const sameTag = (a: string, b: string) => lowerCase(a) === lowerCase(b);

/** Numéro du dernier chargement : la réponse d'un onglet ou d'un tag quitté entre-temps est ignorée. */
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
    const result = await (tag.value ? listFiles(status.value, tag.value) : listFiles(status.value));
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

/** Remplit la liste « Tous les tags ». En cas d'échec, la liste précédente est gardée : le filtre reste utilisable. */
async function loadTags(): Promise<void> {
  try {
    tagLabels.value = await listTags();
  } catch {
    // La liste des fichiers signale déjà une session expirée ou une panne ; rien à ajouter ici.
  }
}

function chooseTag(): void {
  notice.value = null;
  void load();
}

/** Clic sur une pastille : ce tag devient le filtre. */
function selectTag(label: string): void {
  if (label === tag.value) return;
  if (!tagLabels.value.some((known) => sameTag(known, label))) {
    // Liste des tags en retard (tag posé ailleurs) : le tag est ajouté pour que le filtre l'affiche,
    // puis la liste est rechargée dans l'ordre du serveur.
    tagLabels.value = [...tagLabels.value, label];
    void loadTags();
  }
  tag.value = label;
  chooseTag();
}

function drop(file: FileSummary): void {
  files.value = files.value.filter((f) => f.token !== file.token);
}

async function remove(file: FileSummary): Promise<void> {
  notice.value = null;
  try {
    await deleteFile(file.token);
    drop(file);
    await refreshTagFilter();
  } catch (error) {
    switch (kindOf(error)) {
      case 'session-expired':
        return leaveExpiredSession();
      case 'unknown':
        // Déjà supprimé ailleurs (autre appareil, autre onglet) : la ligne n'a plus lieu d'être.
        drop(file);
        // Avant le message : un rechargement de la liste efface le message affiché.
        await refreshTagFilter();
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

/** Rôles de fermeture qui portent le résultat de l'envoi : les seuls acceptés pendant l'enregistrement. */
const EDITOR_RESULTS = ['saved', 'unknown', 'session-expired'];

async function editTags(file: FileSummary): Promise<void> {
  notice.value = null;
  let saving = false;
  const modal = await modalController.create({
    component: TagsEditor,
    componentProps: { file, onSaving: (value: boolean) => (saving = value) },
    cssClass: 'ds-tags-modal',
    // Pendant l'envoi, ni le fond, ni Échap, ni le geste ne ferment la fenêtre : la réponse serait perdue.
    canDismiss: async (_data?: unknown, role?: string) => !saving || EDITOR_RESULTS.includes(role ?? ''),
  });
  await modal.present();
  const { data, role } = await modal.onDidDismiss<FileSummary>();
  switch (role) {
    case 'saved':
      return afterTagsSaved(data!);
    case 'unknown':
      drop(file);
      await refreshTagFilter();
      notice.value = { tone: 'info', text: 'Ce fichier avait déjà été supprimé.' };
      return;
    case 'session-expired':
      return leaveExpiredSession();
  }
}

async function afterTagsSaved(saved: FileSummary): Promise<void> {
  files.value = files.value.map((f) => (f.token === saved.token ? saved : f));
  const current = await refreshTagFilter();
  if (current && !saved.tags.some((label) => sameTag(label, current))) drop(saved);
}

/**
 * Recharge la liste des tags après un changement (tags modifiés, fichier supprimé). Si le tag filtré
 * n'existe plus, on revient à « Tous les tags » plutôt qu'une liste vide trompeuse.
 *
 * @returns le tag encore filtré, dans l'écriture du serveur ; null sans filtre ou après retour à « Tous les tags »
 */
async function refreshTagFilter(): Promise<string | null> {
  await loadTags();
  if (!tag.value) return null;
  const current = tagLabels.value.find((label) => sameTag(label, tag.value));
  if (!current) {
    tag.value = '';
    await load();
    return null;
  }
  tag.value = current;
  return current;
}

// Ionic garde la page en mémoire : la liste est rechargée à chaque retour sur la page.
onIonViewWillEnter(() => {
  void load();
  void loadTags();
});
</script>

<style scoped>
.ds-title {
  margin: 0;
  font-size: 24px;
  font-weight: 700;
  line-height: 32px;
  color: var(--ds-black);
}

.ds-filters {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
}

.ds-tag-filter {
  padding: 5px 8px;
  font: inherit;
  font-size: 13px;
  line-height: 16px;
  color: var(--ds-ink);
  background: #fff;
  border: 1px solid #f3d6c6;
  border-radius: 8px;
  cursor: pointer;
}

.ds-visually-hidden {
  position: absolute;
  width: 1px;
  height: 1px;
  overflow: hidden;
  clip-path: inset(50%);
  white-space: nowrap;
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
  color: #a45c1b;
  text-decoration: none;
  background: rgba(255, 129, 45, 0.06);
  border: 1px solid rgba(205, 94, 20, 0.5);
  border-radius: 6px;
  cursor: pointer;
}

/* Mobile : les onglets occupent toute la largeur (maquette). */
@media (max-width: 640px) {
  .ds-filters {
    flex-direction: column;
    align-items: stretch;
  }

  .ds-tabs {
    display: flex;
    align-self: stretch;
  }

  .ds-tabs__tab {
    flex: 1 0 0;
  }
}
</style>
