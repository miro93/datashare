const SELECTOR = 'meta[name="robots"][data-ds-noindex]';

/**
 * Demande aux moteurs de recherche de ne pas indexer la page affichée (lien privé). À retirer en
 * quittant la page : avec Ionic, une page peut rester montée derrière la suivante.
 */
export function hideFromSearchEngines(): void {
  if (document.head.querySelector(SELECTOR)) return;
  const meta = document.createElement('meta');
  meta.name = 'robots';
  meta.content = 'noindex, nofollow';
  meta.setAttribute('data-ds-noindex', '');
  document.head.appendChild(meta);
}

export function showToSearchEngines(): void {
  document.head.querySelector(SELECTOR)?.remove();
}
