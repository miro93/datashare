import { App } from '@capacitor/app';
import { Browser } from '@capacitor/browser';
import { Capacitor } from '@capacitor/core';
import Keycloak from 'keycloak-js';
import { reactive, readonly } from 'vue';

import { tokenStore } from './tokenStore';

import { config } from '@/config';

export interface Profile {
  id: string;
  email: string;
  firstName?: string;
  lastName?: string;
  hasAvatar: boolean;
}

const state = reactive({
  /** Faux tant que l'état de connexion n'est pas connu (évite d'afficher le mauvais en-tête). */
  ready: false,
  authenticated: false,
  profile: null as Profile | null,
});

const keycloak = new Keycloak({ url: config.keycloakUrl, realm: config.realm, clientId: config.clientId });

const isNative = () => Capacitor.isNativePlatform();
const webRedirectUri = (path = '/') => `${window.location.origin}${path}`;

let markAuthReady: () => void;
const authReady = new Promise<void>((resolve) => {
  markAuthReady = resolve;
});

/** Se résout quand l'état de connexion est connu (que la connexion ait réussi ou non). */
export function whenAuthReady(): Promise<void> {
  return authReady;
}

async function persistTokens(): Promise<void> {
  if (!isNative() || !keycloak.token || !keycloak.refreshToken) return;
  await tokenStore.save({ token: keycloak.token, refreshToken: keycloak.refreshToken, idToken: keycloak.idToken });
}

async function onSignedOut(): Promise<void> {
  state.authenticated = false;
  state.profile = null;
  if (isNative()) await tokenStore.clear();
}

/** Jeton d'accès valide, renouvelé s'il expire dans moins de 30 secondes. */
export async function getAccessToken(): Promise<string | undefined> {
  if (!keycloak.authenticated) return undefined;
  try {
    await keycloak.updateToken(30);
    return keycloak.token;
  } catch {
    await onSignedOut();
    return undefined;
  }
}

async function loadProfile(): Promise<void> {
  const token = await getAccessToken();
  if (!token) return;
  const response = await fetch(`${config.apiUrl}/me`, { headers: { Authorization: `Bearer ${token}` } });
  state.profile = response.ok ? ((await response.json()) as Profile) : null;
}

/**
 * Apps natives : la connexion se fait dans le navigateur du système, qui revient dans l'app par
 * un lien profond. On recharge alors l'app avec la réponse de Keycloak dans l'URL, pour que
 * keycloak-js termine l'échange du code (PKCE) comme sur le web.
 */
async function listenForNativeRedirect(): Promise<void> {
  await App.addListener('appUrlOpen', ({ url }) => {
    if (!url.startsWith(config.nativeRedirectUri)) return;
    void Browser.close().catch(() => undefined);
    const fragment = url.split('#')[1];
    const page = takePageAfterLogin();
    window.location.replace(fragment ? `${page}#${fragment}` : page);
  });
}

/** Page à rouvrir après une connexion native (issue #24) : survit au rechargement de l'app. */
const PAGE_AFTER_LOGIN = 'datashare.pageAfterLogin';

/** Seul un chemin interne est retenu (« /… » mais pas « //hôte… ») : pas de redirection ouverte. */
function rememberPageAfterLogin(path: string): void {
  if (path.startsWith('/') && !path.startsWith('//') && !path.startsWith('/\\')) {
    sessionStorage.setItem(PAGE_AFTER_LOGIN, path);
  } else {
    sessionStorage.removeItem(PAGE_AFTER_LOGIN);
  }
}

function takePageAfterLogin(): string {
  const page = sessionStorage.getItem(PAGE_AFTER_LOGIN) ?? '/';
  sessionStorage.removeItem(PAGE_AFTER_LOGIN);
  return page;
}

export async function initAuth(): Promise<void> {
  keycloak.onAuthSuccess = () => void persistTokens();
  keycloak.onAuthRefreshSuccess = () => void persistTokens();
  keycloak.onAuthLogout = () => void onSignedOut();

  try {
    if (isNative()) {
      await listenForNativeRedirect();
      const stored = await tokenStore.load();
      state.authenticated = await keycloak.init({ pkceMethod: 'S256', checkLoginIframe: false, ...stored });
    } else {
      state.authenticated = await keycloak.init({
        pkceMethod: 'S256',
        // Retrouve la session Keycloak sans quitter la page, dans une iframe invisible.
        onLoad: 'check-sso',
        silentCheckSsoRedirectUri: `${window.location.origin}/silent-check-sso.html`,
        checkLoginIframe: false,
      });
    }
    if (state.authenticated) await loadProfile();
  } catch {
    await onSignedOut();
  } finally {
    state.ready = true;
    markAuthReady();
  }
}

/**
 * `redirectPath` est la page à rouvrir après la connexion : Keycloak y ramène sur le web ; dans les
 * apps natives, elle est retenue jusqu'au retour par lien profond.
 */
export async function login(redirectPath = '/'): Promise<void> {
  if (isNative()) {
    rememberPageAfterLogin(redirectPath);
    await Browser.open({ url: await keycloak.createLoginUrl({ redirectUri: config.nativeRedirectUri }) });
  } else {
    await keycloak.login({ redirectUri: webRedirectUri(redirectPath) });
  }
}

export async function logout(): Promise<void> {
  if (isNative()) {
    const url = keycloak.createLogoutUrl({ redirectUri: config.nativeRedirectUri });
    await onSignedOut();
    await keycloak.clearToken();
    await Browser.open({ url });
  } else {
    await keycloak.logout({ redirectUri: webRedirectUri() });
  }
}

/**
 * Oublie localement une session que l'API refuse (401) alors que le jeton semblait encore valide :
 * l'utilisateur redevient visiteur sans que Keycloak soit ouvert.
 */
export async function forgetSession(): Promise<void> {
  await onSignedOut();
  await keycloak.clearToken();
}

const publicState = readonly(state);

export function useAuth(): { state: typeof publicState; login: typeof login; logout: typeof logout } {
  return { state: publicState, login, logout };
}
