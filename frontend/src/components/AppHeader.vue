<template>
  <header class="ds-header">
    <div class="ds-header__inner">
      <a href="/" class="ds-brand ds-focusable" @click.prevent="goHome">DataShare</a>
      <nav v-if="state.ready" class="ds-header__actions" aria-label="Compte">
        <template v-if="state.authenticated">
          <span v-if="state.profile" class="ds-user" data-testid="user-email">{{ state.profile.email }}</span>
          <button type="button" class="ds-btn ds-btn--dark ds-space" @click="router.push('/mon-espace')">
            Mon espace
          </button>
          <button type="button" class="ds-btn ds-btn--ghost" @click="logout">Déconnexion</button>
        </template>
        <button v-else type="button" class="ds-btn ds-btn--dark" @click="login()">Se connecter</button>
      </nav>
    </div>
  </header>
</template>

<script setup lang="ts">
import { useRouter } from 'vue-router';

import { useAuth } from '@/auth/auth';
import { requestHomeReset } from '@/navigation/homeReset';

const { state, login, logout } = useAuth();
const router = useRouter();

/** Le logo ramène à l'accueil vide, y compris depuis l'accueil lui-même (après un dépôt). */
function goHome(): void {
  requestHomeReset();
  void router.push('/');
}
</script>

<style scoped>
.ds-header__inner {
  display: flex;
  align-items: center;
  gap: 10px;
  max-width: 1280px;
  margin: 0 auto;
  padding: 16px;
}

.ds-brand {
  flex: 1 0 0;
  min-width: 1px;
  margin: 0;
  font-size: 32px;
  font-weight: 700;
  line-height: 40px;
  white-space: nowrap;
  color: var(--ds-black);
  text-decoration: none;
}

.ds-header__actions {
  display: flex;
  align-items: center;
  gap: 10px;
}

.ds-user {
  max-width: 240px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--ds-black);
}

@media (max-width: 640px) {
  /* Faute de place, les boutons passent sous le logo, alignés à droite, plutôt que de le recouvrir. */
  .ds-header__inner {
    flex-wrap: wrap;
    row-gap: 8px;
  }

  .ds-brand {
    flex: 1 0 auto;
    font-size: 28px;
  }

  .ds-header__actions {
    margin-left: auto;
  }

  /* Faute de place : l'email est masqué sur mobile. */
  .ds-user {
    display: none;
  }
}
</style>
