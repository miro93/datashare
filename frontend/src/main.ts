import { IonicVue } from '@ionic/vue';
import { createApp } from 'vue';

import App from './App.vue';
import { initAuth } from './auth/auth';
import router from './router';

/* Core CSS required for Ionic components to work properly */
import '@ionic/vue/css/core.css';

/* Basic CSS for apps built with Ionic */
import '@ionic/vue/css/normalize.css';
import '@ionic/vue/css/structure.css';
import '@ionic/vue/css/typography.css';

/* Optional CSS utils that can be commented out */
import '@ionic/vue/css/padding.css';
import '@ionic/vue/css/float-elements.css';
import '@ionic/vue/css/text-alignment.css';
import '@ionic/vue/css/text-transformation.css';
import '@ionic/vue/css/flex-utils.css';
import '@ionic/vue/css/display.css';

/* Theme variables */
import './theme/variables.css';

const app = createApp(App).use(IonicVue).use(router);

// L'état de connexion est déterminé avant l'affichage : au retour de Keycloak, l'URL contient
// encore le code d'autorisation, que keycloak-js doit consommer avant le routeur.
initAuth()
  .then(() => router.isReady())
  .then(() => app.mount('#app'));
