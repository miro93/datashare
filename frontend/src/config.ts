/**
 * Adresses de Keycloak et de l'API. Sur le web, elles sont déduites de l'origine de la page
 * (tout passe par Traefik). Dans les apps natives, la page est servie par l'app elle-même :
 * VITE_KEYCLOAK_URL et VITE_API_URL doivent alors être fournies au build (voir .env.example).
 */
export const config = {
  keycloakUrl: import.meta.env.VITE_KEYCLOAK_URL ?? `${window.location.origin}/auth`,
  apiUrl: import.meta.env.VITE_API_URL ?? `${window.location.origin}/api/v1`,
  realm: 'datashare',
  clientId: 'datashare-app',
  /** Lien profond qui ramène dans l'app native après la connexion (déclaré dans Android et iOS). */
  nativeRedirectUri: 'io.github.miro93.datashare://callback',
};
