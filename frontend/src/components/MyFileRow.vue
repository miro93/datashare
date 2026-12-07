<template>
  <li class="ds-row" :class="{ 'ds-row--expired': expired }">
    <img class="ds-row__icon" :src="fileImage" alt="" width="24" height="24" />
    <div class="ds-row__text">
      <p class="ds-row__name" data-testid="file-name" :title="file.name">{{ file.name }}</p>
      <p class="ds-row__meta" data-testid="file-meta">
        {{ formatSize(file.size) }} · envoyé le {{ formatSentDate(file.uploadedAt) }} ·
        <span :class="{ 'ds-row__expired': expired }">{{ expired ? 'Expiré' : expiryShort(file.expiresAt) }}</span>
      </p>
      <ul v-if="file.tags.length" class="ds-row__tags" data-testid="tags">
        <li v-for="tag in file.tags" :key="tag">
          <button
            type="button"
            class="ds-row__tag ds-focusable"
            :aria-label="`Filtrer sur le tag ${tag}`"
            @click="emit('select-tag', tag)"
          >
            {{ tag }}
          </button>
        </li>
      </ul>
    </div>

    <ion-icon
      v-if="file.passwordProtected"
      class="ds-row__lock"
      data-testid="lock"
      :icon="lockClosedOutline"
      role="img"
      aria-label="Protégé par mot de passe"
    />

    <p v-if="expired" class="ds-row__gone">Ce fichier a expiré, il n'est plus stocké chez nous</p>

    <div class="ds-row__actions">
      <button
        type="button"
        class="ds-row__action ds-focusable"
        data-testid="edit-tags"
        :aria-label="`Tags de ${file.name}`"
        @click="emit('edit-tags')"
      >
        <ion-icon :icon="pricetagOutline" aria-hidden="true" />
        Tags
      </button>
      <button
        type="button"
        class="ds-row__action ds-focusable"
        data-testid="delete"
        :aria-label="`Supprimer ${file.name}`"
        @click="confirmDelete"
      >
        <ion-icon :icon="trashOutline" aria-hidden="true" />
        Supprimer
      </button>
      <router-link
        v-if="!expired"
        :to="downloadPath"
        class="ds-row__action ds-focusable"
        data-testid="open"
        :aria-label="`Accéder à ${file.name}`"
      >
        Accéder
        <ion-icon :icon="arrowForwardOutline" aria-hidden="true" />
      </router-link>
    </div>

    <!-- Mobile : les actions passent dans un menu. -->
    <button
      type="button"
      class="ds-row__more ds-focusable"
      :aria-label="`Actions pour ${file.name}`"
      @click="openActions"
    >
      <ion-icon :icon="ellipsisVertical" aria-hidden="true" />
    </button>
  </li>
</template>

<script setup lang="ts">
import { actionSheetController, alertController, IonIcon } from '@ionic/vue';
import {
  arrowForwardOutline,
  ellipsisVertical,
  lockClosedOutline,
  pricetagOutline,
  trashOutline,
} from 'ionicons/icons';
import { computed } from 'vue';
import { useRouter } from 'vue-router';

import type { FileSummary } from '@/api/myFiles';
import fileImage from '@/assets/file-image.svg';
import { expiryShort, formatSentDate, formatSize } from '@/utils/format';

const props = defineProps<{ file: FileSummary }>();
const emit = defineEmits<{ delete: []; 'select-tag': [tag: string]; 'edit-tags': [] }>();

const router = useRouter();

const expired = computed(() => props.file.status === 'expired');
const downloadPath = computed(() => `/${props.file.token}`);

/** Demande confirmation ; « delete » n'est émis que si l'utilisateur confirme. */
async function confirmDelete(): Promise<void> {
  const alert = await alertController.create({
    message: `Supprimer ${props.file.name} ? Cette action est définitive.`,
    buttons: [
      { text: 'Annuler', role: 'cancel' },
      { text: 'Supprimer', role: 'confirm' },
    ],
  });
  await alert.present();
  const { role } = await alert.onDidDismiss();
  if (role === 'confirm') emit('delete');
}

/** Menu « ⋮ » : le rôle du bouton choisi indique l'action. */
async function openActions(): Promise<void> {
  const sheet = await actionSheetController.create({
    header: props.file.name,
    buttons: [
      ...(expired.value ? [] : [{ text: 'Accéder', role: 'open', icon: arrowForwardOutline }]),
      { text: 'Modifier les tags', role: 'edit-tags', icon: pricetagOutline },
      { text: 'Supprimer', role: 'destructive', icon: trashOutline },
      { text: 'Annuler', role: 'cancel' },
    ],
  });
  await sheet.present();
  const { role } = await sheet.onDidDismiss();
  if (role === 'open') await router.push(downloadPath.value);
  else if (role === 'edit-tags') emit('edit-tags');
  else if (role === 'destructive') await confirmDelete();
}
</script>

<style scoped>
.ds-row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 8px 12px;
  list-style: none;
  background: #fff8f3;
  border: 1px solid #f6e4d8;
  border-radius: 8px;
}

.ds-row__icon {
  flex: none;
  display: block;
}

.ds-row__text {
  flex: 1 0 0;
  min-width: 1px;
}

.ds-row__name {
  margin: 0;
  overflow: hidden;
  font-size: 14px;
  font-weight: 600;
  line-height: 20px;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--ds-black);
}

.ds-row__meta {
  margin: 0;
  overflow: hidden;
  font-size: 12px;
  line-height: 16px;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: #5f5a56;
}

.ds-row__tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  margin: 4px 0 0;
  padding: 0;
  list-style: none;
}

.ds-row__tags > li {
  display: flex;
  min-width: 0;
  max-width: 100%;
}

/* Même pastille que la saisie de tags (TagInput). */
.ds-row__tag {
  max-width: 100%;
  overflow: hidden;
  padding: 2px 10px;
  font: inherit;
  font-size: 12px;
  line-height: 16px;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: #a45c1b;
  background: rgba(255, 129, 45, 0.06);
  border: 1px solid rgba(205, 94, 20, 0.5);
  border-radius: 999px;
  cursor: pointer;
}

.ds-row__expired {
  color: #ec221f;
}

.ds-row__lock {
  flex: none;
  font-size: 16px;
  color: var(--ds-ink);
}

.ds-row__gone {
  flex: none;
  margin: 0;
  font-size: 12px;
  line-height: 16px;
  color: #5f5a56;
}

.ds-row__actions {
  flex: none;
  display: flex;
  gap: 8px;
}

.ds-row__action {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 10px;
  font: inherit;
  font-size: 13px;
  line-height: 16px;
  white-space: nowrap;
  color: #a45c1b;
  text-decoration: none;
  background: rgba(255, 129, 45, 0.06);
  border: 1px solid rgba(205, 94, 20, 0.5);
  border-radius: 6px;
  cursor: pointer;
}

.ds-row__action ion-icon {
  flex: none;
  font-size: 14px;
}

.ds-row__more {
  display: none;
  flex: none;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  padding: 0;
  color: #a45c1b;
  background: rgba(255, 129, 45, 0.06);
  border: 1px solid rgba(205, 94, 20, 0.5);
  border-radius: 6px;
  cursor: pointer;
}

/* Mobile : un seul bouton « ⋮ » à la place des actions ; « Expiré » suffit sur la seconde ligne. */
@media (max-width: 640px) {
  .ds-row__actions,
  .ds-row__gone {
    display: none;
  }

  .ds-row__more {
    display: inline-flex;
  }
}
</style>
