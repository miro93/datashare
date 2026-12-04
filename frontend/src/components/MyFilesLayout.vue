<template>
  <!-- Bureau : le menu est une barre latérale fixe. Mobile (640 px et moins) : il s'ouvre par ☰. -->
  <ion-split-pane class="ds-split" content-id="my-files-main" when="(min-width: 641px)">
    <ion-menu class="ds-menu" content-id="my-files-main" menu-id="my-files-menu" aria-label="Navigation">
      <div class="ds-menu__inner">
        <div class="ds-menu__top">
          <ion-menu-toggle menu="my-files-menu">
            <button type="button" class="ds-menu__close ds-focusable" aria-label="Fermer le menu">
              <ion-icon :icon="closeOutline" aria-hidden="true" />
            </button>
          </ion-menu-toggle>
          <router-link to="/" class="ds-menu__brand ds-focusable">DataShare</router-link>
        </div>
        <nav class="ds-menu__nav" aria-label="Mon espace">
          <router-link to="/mon-espace" class="ds-menu__item ds-focusable" aria-current="page">
            Mes fichiers
          </router-link>
        </nav>
        <AppFooter class="ds-menu__footer" />
      </div>
    </ion-menu>

    <div id="my-files-main" class="ion-page ds-pane">
      <header class="ds-bar">
        <ion-menu-button class="ds-bar__menu" menu="my-files-menu" aria-label="Ouvrir le menu" />
        <div class="ds-bar__actions">
          <router-link to="/" class="ds-btn ds-btn--dark ds-bar__add">Ajouter des fichiers</router-link>
          <button type="button" class="ds-bar__logout ds-focusable" @click="logout">
            <ion-icon :icon="logOutOutline" aria-hidden="true" />
            Déconnexion
          </button>
        </div>
      </header>
      <ion-content class="ds-content">
        <main class="ds-content__main">
          <slot />
        </main>
      </ion-content>
    </div>
  </ion-split-pane>
</template>

<script setup lang="ts">
import { IonContent, IonIcon, IonMenu, IonMenuButton, IonMenuToggle, IonSplitPane } from '@ionic/vue';
import { closeOutline, logOutOutline } from 'ionicons/icons';

import { useAuth } from '@/auth/auth';
import AppFooter from '@/components/AppFooter.vue';

const { logout } = useAuth();
</script>

<style scoped>
.ds-split {
  --border: 0;
  --side-width: 256px;
  --side-min-width: 256px;
  --side-max-width: 256px;
}

.ds-menu {
  --width: 256px;
  --background: var(--ds-gradient);
}

.ds-menu__inner {
  display: flex;
  flex-direction: column;
  gap: 24px;
  height: 100%;
  padding: 16px 0 0;
}

.ds-menu__top {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 0 24px;
}

.ds-menu__close {
  display: flex;
  padding: 0;
  font-size: 24px;
  color: #fff;
  background: none;
  border: 0;
  cursor: pointer;
}

.ds-menu__brand {
  font-size: 32px;
  font-weight: 700;
  line-height: 40px;
  color: #fff;
  text-decoration: none;
}

.ds-menu__nav {
  flex: 1 0 auto;
  padding: 0 24px;
}

.ds-menu__item {
  display: block;
  padding: 8px 16px;
  font-size: 14px;
  font-weight: 600;
  line-height: 20px;
  color: #a4471f;
  text-decoration: none;
  background: rgba(255, 237, 225, 0.85);
  border-radius: 8px;
}

.ds-menu__footer :deep(.ds-footer__inner) {
  padding: 16px 24px;
  font-size: 14px;
}

.ds-pane {
  background: #fffaf5;
}

.ds-bar {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px 24px;
  background: #fdeee4;
  border-bottom: 1px solid #f6e0d2;
}

.ds-bar__menu {
  --color: var(--ds-ink);
  --padding-start: 0;
  --padding-end: 0;
}

.ds-bar__actions {
  display: flex;
  align-items: center;
  gap: 16px;
  margin-inline-start: auto;
}

.ds-bar__add {
  padding: 8px 12px;
  font-size: 14px;
  text-decoration: none;
}

.ds-bar__logout {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 8px 0;
  font: inherit;
  font-size: 14px;
  line-height: 16px;
  color: #ba681f;
  background: none;
  border: 0;
  cursor: pointer;
}

.ds-content {
  --background: #fffaf5;
}

.ds-content__main {
  display: flex;
  flex-direction: column;
  gap: 16px;
  padding: 24px;
}

@media (max-width: 640px) {
  .ds-bar {
    padding: 8px 16px;
  }

  .ds-bar__actions {
    gap: 12px;
  }

  .ds-content__main {
    padding: 24px 16px;
  }
}
</style>
