import { Capacitor } from '@capacitor/core';
import { createRouter, createWebHistory } from '@ionic/vue-router';
import type { RouteRecordRaw } from 'vue-router';

import { login, useAuth, whenAuthReady } from '../auth/auth';
import HomePage from '../views/HomePage.vue';

const routes: RouteRecordRaw[] = [
  {
    path: '/',
    name: 'Home',
    component: HomePage,
  },
  {
    path: '/mon-espace',
    name: 'MyFiles',
    // Chargées à la demande : l'accueil n'embarque pas le code des autres pages.
    component: () => import('../views/MyFilesPage.vue'),
    meta: { requiresAuth: true },
  },
  {
    // Lien de téléchargement : l'adresse du site suivie du jeton du fichier (22 caractères).
    path: '/:token([A-Za-z0-9_-]{22})',
    name: 'Download',
    component: () => import('../views/DownloadPage.vue'),
  },
];

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
});

// Les pages réservées exigent une connexion. La navigation initiale démarre avant que l'état de
// connexion soit connu : on l'attend avant de décider.
router.beforeEach(async (to) => {
  if (!to.meta.requiresAuth) return true;
  await whenAuthReady();
  if (useAuth().state.authenticated) return true;
  try {
    await login(to.fullPath);
    // Apps natives : la connexion s'ouvre dans le navigateur du système ; on attend sur l'accueil,
    // le retour par lien profond rouvrira la page demandée.
    return Capacitor.isNativePlatform() ? '/' : false;
  } catch {
    // Keycloak injoignable : on reste sur l'accueil plutôt que de laisser la navigation en erreur.
    return '/';
  }
});

export default router;
