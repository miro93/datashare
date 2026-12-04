<template>
  <ion-page>
    <ion-content :fullscreen="true">
      <div class="ds-page">
        <AppHeader />

        <main class="ds-main">
          <section class="ds-card">
            <h1 class="ds-card__title">Mes fichiers</h1>
          </section>
        </main>
      </div>
    </ion-content>
  </ion-page>
</template>

<script setup lang="ts">
import { IonContent, IonPage } from '@ionic/vue';

import AppHeader from '@/components/AppHeader.vue';
</script>
