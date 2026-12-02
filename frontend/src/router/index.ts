import { createRouter, createWebHistory } from '@ionic/vue-router';
import type { RouteRecordRaw } from 'vue-router';

import DownloadPage from '../views/DownloadPage.vue';
import HomePage from '../views/HomePage.vue';

const routes: RouteRecordRaw[] = [
  {
    path: '/',
    name: 'Home',
    component: HomePage,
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

export default router;
