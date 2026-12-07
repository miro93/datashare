<template>
  <ion-page>
    <ion-content :fullscreen="true" class="ds-home">
      <div class="ds-page">
        <AppHeader />

        <main class="ds-main" :class="{ 'ds-main--card': file }">
          <UploadCard v-if="file" :file="file" @change="pickFile" />
          <template v-else>
            <AppCallout v-if="sessionExpired" tone="warning" role="status" class="ds-session">
              Votre session a expiré. Reconnectez-vous.
            </AppCallout>
            <h1 class="ds-title">Tu veux partager un fichier ?</h1>
            <div class="ds-halo">
              <button type="button" class="ds-upload ds-focusable" aria-label="Ajouter un fichier" @click="pickFile">
                <img :src="uploadCloud" alt="" width="48" height="48" />
              </button>
            </div>
          </template>
          <input ref="picker" type="file" hidden data-testid="file-picker" @change="onPicked" />
        </main>

        <AppFooter :class="{ 'ds-footer--under-card': file }" />
      </div>
    </ion-content>
  </ion-page>
</template>

<script setup lang="ts">
import { IonContent, IonPage } from '@ionic/vue';
import { computed, ref, watch } from 'vue';
import { useRoute } from 'vue-router';

import uploadCloud from '@/assets/upload-cloud.svg';
import AppCallout from '@/components/AppCallout.vue';
import AppFooter from '@/components/AppFooter.vue';
import AppHeader from '@/components/AppHeader.vue';
import UploadCard from '@/components/UploadCard.vue';
import { homeResets } from '@/navigation/homeReset';

const picker = ref<HTMLInputElement | null>(null);
const route = useRoute();

/** Retour depuis une page réservée dont la session a expiré (voir MyFilesPage). */
const sessionExpired = computed(() => route.query.session === 'expired');
const file = ref<File | null>(null);

// Le logo vide l'accueil : la carte disparaît, ce qui annule un envoi en cours.
watch(homeResets, () => {
  file.value = null;
});

function pickFile(): void {
  picker.value?.click();
}

/** Une sélection annulée (liste vide) garde le fichier déjà choisi. */
function onPicked(): void {
  const chosen = picker.value?.files?.[0];
  if (chosen) file.value = chosen;
  // Vider l'input permet de rechoisir le même fichier après « Changer ».
  if (picker.value) picker.value.value = '';
}
</script>

<style scoped>
.ds-home {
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
  gap: 24px;
  padding: 24px;
}

.ds-title {
  margin: 0;
  font-size: 30px;
  font-weight: 300;
  line-height: 40px;
  text-align: center;
  color: var(--ds-black);
}

.ds-session {
  max-width: 544px;
}

.ds-halo {
  display: flex;
  padding: 24px;
  background: var(--ds-halo);
  border-radius: 240px;
}

.ds-upload {
  display: flex;
  padding: 24px;
  background: var(--ds-night);
  border: 0;
  border-radius: 240px;
  cursor: pointer;
}

/* Mobile : la carte de dépôt est collée en bas de l'écran (maquettes iPhone). */
@media (max-width: 767px) {
  .ds-main--card {
    justify-content: flex-end;
    padding: 24px 0 0;
  }

  /* Pas de pied de page sous la carte, comme sur les maquettes iPhone (issue #18). */
  .ds-footer--under-card {
    display: none;
  }
}

.ds-upload img {
  display: block;
}
</style>
