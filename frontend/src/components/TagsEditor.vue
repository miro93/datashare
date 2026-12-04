<template>
  <ion-content class="ds-editor">
    <form class="ds-editor__form" novalidate @submit.prevent="save">
      <h2 class="ds-editor__title">Tags de {{ file.name }}</h2>

      <TagInput ref="input" v-model="tags" label="Tags" :disabled="saving" />

      <AppCallout v-if="failed" tone="error" role="alert">
        Les tags n'ont pas pu être enregistrés. Réessayez dans quelques instants.
      </AppCallout>

      <div class="ds-editor__buttons">
        <button type="button" class="ds-btn ds-btn--ghost" :disabled="saving" @click="cancel">Annuler</button>
        <button type="submit" class="ds-btn ds-btn--dark" :disabled="saving">Enregistrer</button>
      </div>
    </form>
  </ion-content>
</template>

<script setup lang="ts">
import { IonContent, modalController } from '@ionic/vue';
import { ref, useTemplateRef, watch } from 'vue';

import { MyFilesError, updateTags, type FileSummary } from '@/api/myFiles';
import AppCallout from '@/components/AppCallout.vue';
import TagInput from '@/components/TagInput.vue';

/**
 * Contenu de la fenêtre « Tags de <nom> », ouverte par modalController.
 * Rôles de fermeture : « saved » (avec le fichier à jour), « cancel », « unknown » (fichier disparu)
 * et « session-expired » ; la page décide de la suite. L'événement « saving » signale le début et la fin
 * de l'envoi : la page empêche alors de fermer la fenêtre autrement que par son résultat.
 */
const props = defineProps<{ file: FileSummary }>();
const emit = defineEmits<{ saving: [saving: boolean] }>();

const tags = ref<string[]>([...props.file.tags]);
const saving = ref(false);
const failed = ref(false);
const input = useTemplateRef<InstanceType<typeof TagInput>>('input');

watch(saving, (value) => emit('saving', value));

function cancel(): void {
  void modalController.dismiss(undefined, 'cancel');
}

async function save(): Promise<void> {
  // Texte tapé sans Entrée : ajouté comme tag, ou rien n'est envoyé s'il est refusé.
  if (!input.value?.commitPending()) return;
  saving.value = true;
  failed.value = false;
  try {
    const saved = await updateTags(props.file.token, tags.value);
    await modalController.dismiss(saved, 'saved');
  } catch (error) {
    const kind = error instanceof MyFilesError ? error.kind : 'failed';
    if (kind === 'failed') {
      failed.value = true;
      saving.value = false;
      return;
    }
    await modalController.dismiss(undefined, kind);
  }
}
</script>

<style scoped>
.ds-editor__form {
  display: flex;
  flex-direction: column;
  gap: 16px;
  padding: 24px;
}

.ds-editor__title {
  margin: 0;
  overflow-wrap: anywhere;
  font-size: 20px;
  font-weight: 700;
  line-height: 28px;
  color: var(--ds-black);
}

.ds-editor__buttons {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
</style>
