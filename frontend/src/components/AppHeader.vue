<template>
  <header class="ds-header">
    <div class="ds-header__inner">
      <p class="ds-brand">DataShare</p>
      <nav v-if="state.ready" class="ds-header__actions" aria-label="Compte">
        <template v-if="state.authenticated">
          <span v-if="state.profile" class="ds-user" data-testid="user-email">{{ state.profile.email }}</span>
          <button
            type="button"
            class="ds-btn ds-btn--dark ds-space"
            disabled
            title="Mon espace arrive avec la gestion des fichiers"
          >
            Mon espace
          </button>
          <button type="button" class="ds-btn ds-btn--ghost" @click="logout">Déconnexion</button>
        </template>
        <button v-else type="button" class="ds-btn ds-btn--dark" @click="login">Se connecter</button>
      </nav>
    </div>
  </header>
</template>

<script setup lang="ts">
import { useAuth } from '@/auth/auth';

const { state, login, logout } = useAuth();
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
  .ds-brand {
    font-size: 28px;
  }

  /* Faute de place : l'email et « Mon espace » (encore inactif) sont masqués sur mobile. */
  .ds-user,
  .ds-space {
    display: none;
  }
}
</style>
