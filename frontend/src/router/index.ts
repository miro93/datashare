import { Capacitor } from '@capacitor/core';
import { createRouter, createWebHistory } from '@ionic/vue-router';
import type { RouteRecordRaw } from 'vue-router';

import { login, useAuth, whenAuthReady } from '../auth/auth';
import DownloadPage from '../views/DownloadPage.vue';
import HomePage from '../views/HomePage.vue';
import MyFilesPage from '../views/MyFilesPage.vue';

const routes: RouteRecordRaw[] = [
  {
    path: '/',
    name: 'Home',
    component: HomePage,
  },
  {
    path: '/mon-espace',
    name: 'MyFiles',
    component: MyFilesPage,
    meta: { requiresAuth: true },
  },
  {
    // Lien de téléchargement : l'adresse du site suivie du jeton du fichier (22 caractères).
    path: '/:token([A-Za-z0-9_-]{22})',
    name: 'Download',
    component: DownloadPage,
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
  // Apps natives : pas de retour à une page précise après la connexion, on reste sur l'accueil.
  if (Capacitor.isNativePlatform()) return '/';
  try {
    await login(to.fullPath);
    return false;
  } catch {
    // Keycloak injoignable : on reste sur l'accueil plutôt que de laisser la navigation en erreur.
    return '/';
  }
});

export default router;
