import { readonly, ref } from 'vue';

const resets = ref(0);

/**
 * Nombre de retours à l'accueil demandés par le logo. Aller de « / » à « / » ne déclenche
 * aucune navigation : la page d'accueil surveille ce compteur pour revenir à son état vide.
 */
export const homeResets = readonly(resets);

export function requestHomeReset(): void {
  resets.value++;
}
