<template>
  <ion-page>
    <ion-content :fullscreen="true" class="ds-home">
      <div class="ds-page">
        <AppHeader />

        <main class="ds-main">
          <h1 class="ds-title">Tu veux partager un fichier ?</h1>
          <div class="ds-halo">
            <!-- Le dépôt de fichier arrive avec l'US01 : le bouton est présent mais inactif. -->
            <button
              type="button"
              class="ds-upload ds-focusable"
              disabled
              aria-label="Ajouter un fichier (bientôt disponible)"
            >
              <img :src="uploadCloud" alt="" width="48" height="48" />
            </button>
          </div>
        </main>

        <footer class="ds-footer">
          <p class="ds-footer__inner">Copyright DataShare<span class="ds-copy">©</span> 2025</p>
        </footer>
      </div>
    </ion-content>
  </ion-page>
</template>

<script setup lang="ts">
import { IonContent, IonPage } from '@ionic/vue';

import uploadCloud from '@/assets/upload-cloud.svg';
import AppHeader from '@/components/AppHeader.vue';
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
  cursor: not-allowed;
}

.ds-upload img {
  display: block;
}

.ds-footer__inner {
  max-width: 1280px;
  margin: 0 auto;
  padding: 16px;
  font-family: var(--ds-font-footer);
  font-size: 16px;
  line-height: 24px;
  color: #fff;
}

.ds-copy {
  font-size: 10.32px;
}
</style>
