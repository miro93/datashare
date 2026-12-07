import { beforeEach, describe, expect, test, vi } from 'vitest';

import { forgetSession, getAccessToken, initAuth, login, logout, useAuth } from '@/auth/auth';

const mocks = vi.hoisted(() => {
  const keycloak = {
    init: vi.fn(),
    login: vi.fn(),
    logout: vi.fn(),
    updateToken: vi.fn(),
    clearToken: vi.fn(),
    createLoginUrl: vi.fn(),
    createLogoutUrl: vi.fn(),
    authenticated: false,
    token: undefined as string | undefined,
    refreshToken: undefined as string | undefined,
    idToken: undefined as string | undefined,
    onAuthSuccess: undefined as (() => void) | undefined,
    onAuthLogout: undefined as (() => void) | undefined,
  };
  return {
    keycloak,
    native: { value: false },
    browserOpen: vi.fn(),
    browserClose: vi.fn(async () => undefined),
    addListener: vi.fn(),
    store: { load: vi.fn(), save: vi.fn(), clear: vi.fn() },
  };
});

vi.mock('keycloak-js', () => ({
  default: function Keycloak() {
    return mocks.keycloak;
  },
}));
vi.mock('@capacitor/core', () => ({ Capacitor: { isNativePlatform: () => mocks.native.value } }));
vi.mock('@capacitor/app', () => ({ App: { addListener: mocks.addListener } }));
vi.mock('@capacitor/browser', () => ({ Browser: { open: mocks.browserOpen, close: mocks.browserClose } }));
vi.mock('@/auth/tokenStore', () => ({ tokenStore: mocks.store }));

const profile = { id: 'b2c7…', email: 'claire@example.org', hasAvatar: false };

describe('auth', () => {
  beforeEach(() => {
    sessionStorage.clear();
    vi.clearAllMocks();
    mocks.native.value = false;
    mocks.keycloak.authenticated = false;
    mocks.keycloak.token = undefined;
    mocks.keycloak.refreshToken = undefined;
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => new Response(JSON.stringify(profile), { status: 200 })),
    );
  });

  test('sur le web, la session est recherchée sans redirection et avec PKCE', async () => {
    mocks.keycloak.init.mockResolvedValue(false);
    await initAuth();
    expect(mocks.keycloak.init).toHaveBeenCalledWith(
      expect.objectContaining({ pkceMethod: 'S256', onLoad: 'check-sso' }),
    );
    const { state } = useAuth();
    expect(state.ready).toBe(true);
    expect(state.authenticated).toBe(false);
    expect(fetch).not.toHaveBeenCalled();
  });

  test("une fois connecté, le profil est demandé à l'API avec le jeton Bearer", async () => {
    mocks.keycloak.init.mockImplementation(async () => {
      mocks.keycloak.authenticated = true;
      mocks.keycloak.token = 'jeton-acces';
      return true;
    });
    mocks.keycloak.updateToken.mockResolvedValue(false);
    await initAuth();
    const { state } = useAuth();
    expect(state.authenticated).toBe(true);
    expect(state.profile?.email).toBe('claire@example.org');
    expect(fetch).toHaveBeenCalledWith(expect.stringMatching(/\/api\/v1\/me$/), {
      headers: { Authorization: 'Bearer jeton-acces' },
    });
  });

  test("si le jeton ne peut plus être renouvelé, l'utilisateur est déconnecté", async () => {
    mocks.keycloak.authenticated = true;
    mocks.keycloak.updateToken.mockRejectedValue(new Error('refresh expiré'));
    expect(await getAccessToken()).toBeUndefined();
    expect(useAuth().state.authenticated).toBe(false);
  });

  test('sur le web, la connexion redirige vers Keycloak', async () => {
    await login();
    expect(mocks.keycloak.login).toHaveBeenCalledWith({ redirectUri: `${window.location.origin}/` });
    expect(mocks.browserOpen).not.toHaveBeenCalled();
  });

  test('sur le web, la connexion ramène à la page demandée', async () => {
    await login('/mon-espace');
    expect(mocks.keycloak.login).toHaveBeenCalledWith({ redirectUri: `${window.location.origin}/mon-espace` });
  });

  test("dans l'app native, la connexion s'ouvre dans le navigateur du système avec le lien profond", async () => {
    mocks.native.value = true;
    mocks.keycloak.createLoginUrl.mockResolvedValue('https://auth.example/login');
    await login();
    expect(mocks.keycloak.createLoginUrl).toHaveBeenCalledWith({
      redirectUri: 'io.github.miro93.datashare://callback',
    });
    expect(mocks.browserOpen).toHaveBeenCalledWith({ url: 'https://auth.example/login' });
    expect(mocks.keycloak.login).not.toHaveBeenCalled();
  });

  test("dans l'app native, la page demandée est revisitée après le retour de Keycloak", async () => {
    // Issue #24.
    mocks.native.value = true;
    mocks.keycloak.createLoginUrl.mockResolvedValue('https://auth.example/login');
    mocks.store.load.mockResolvedValue(undefined);
    mocks.keycloak.init.mockResolvedValue(false);
    const replace = vi.fn();
    vi.stubGlobal('location', { ...window.location, origin: window.location.origin, replace });
    await initAuth();
    const listener = mocks.addListener.mock.calls[0][1] as (event: { url: string }) => void;

    await login('/mon-espace?tag=factures');
    listener({ url: 'io.github.miro93.datashare://callback#state=abc&code=xyz' });

    expect(replace).toHaveBeenCalledWith('/mon-espace?tag=factures#state=abc&code=xyz');
    // Utilisée une seule fois : un retour suivant ramène à l'accueil.
    listener({ url: 'io.github.miro93.datashare://callback#state=def&code=uvw' });
    expect(replace).toHaveBeenLastCalledWith('/#state=def&code=uvw');
    vi.unstubAllGlobals();
  });

  test("dans l'app native, une page demandée hors de l'app est ignorée", async () => {
    mocks.native.value = true;
    mocks.keycloak.createLoginUrl.mockResolvedValue('https://auth.example/login');
    mocks.store.load.mockResolvedValue(undefined);
    mocks.keycloak.init.mockResolvedValue(false);
    const replace = vi.fn();
    vi.stubGlobal('location', { ...window.location, origin: window.location.origin, replace });
    await initAuth();
    const listener = mocks.addListener.mock.calls[0][1] as (event: { url: string }) => void;

    await login('//evil.example/piege');
    listener({ url: 'io.github.miro93.datashare://callback#state=abc&code=xyz' });

    expect(replace).toHaveBeenCalledWith('/#state=abc&code=xyz');
    vi.unstubAllGlobals();
  });

  test("dans l'app native, les jetons enregistrés sont relus puis réenregistrés après connexion", async () => {
    mocks.native.value = true;
    mocks.store.load.mockResolvedValue({ token: 'a', refreshToken: 'r' });
    mocks.keycloak.init.mockImplementation(async () => {
      mocks.keycloak.authenticated = true;
      mocks.keycloak.token = 'a2';
      mocks.keycloak.refreshToken = 'r2';
      mocks.keycloak.onAuthSuccess?.();
      return true;
    });
    mocks.keycloak.updateToken.mockResolvedValue(false);
    await initAuth();
    expect(mocks.keycloak.init).toHaveBeenCalledWith(expect.objectContaining({ token: 'a', refreshToken: 'r' }));
    expect(mocks.store.save).toHaveBeenCalledWith({ token: 'a2', refreshToken: 'r2', idToken: undefined });
  });
  test('sur le web, la déconnexion passe par Keycloak', async () => {
    await logout();
    expect(mocks.keycloak.logout).toHaveBeenCalledWith({ redirectUri: `${window.location.origin}/` });
  });

  test("dans l'app native, la déconnexion efface les jetons et ferme la session Keycloak", async () => {
    mocks.native.value = true;
    mocks.keycloak.createLogoutUrl.mockReturnValue('https://auth.example/logout');
    await logout();
    expect(mocks.store.clear).toHaveBeenCalledOnce();
    expect(mocks.keycloak.clearToken).toHaveBeenCalledOnce();
    expect(mocks.browserOpen).toHaveBeenCalledWith({ url: 'https://auth.example/logout' });
    expect(useAuth().state.authenticated).toBe(false);
  });

  test("dans l'app native, le retour par lien profond recharge l'app avec la réponse de Keycloak", async () => {
    mocks.native.value = true;
    mocks.store.load.mockResolvedValue(undefined);
    mocks.keycloak.init.mockResolvedValue(false);
    const replace = vi.fn();
    vi.stubGlobal('location', { ...window.location, origin: window.location.origin, replace });
    await initAuth();
    const listener = mocks.addListener.mock.calls[0][1] as (event: { url: string }) => void;

    listener({ url: 'https://autre-app.example/callback#code=volé' });
    expect(replace).not.toHaveBeenCalled();

    listener({ url: 'io.github.miro93.datashare://callback#state=abc&code=xyz' });
    expect(mocks.browserClose).toHaveBeenCalledOnce();
    expect(replace).toHaveBeenCalledWith('/#state=abc&code=xyz');
    vi.unstubAllGlobals();
  });

  test('une déconnexion signalée par Keycloak vide le profil', async () => {
    mocks.keycloak.init.mockImplementation(async () => {
      mocks.keycloak.authenticated = true;
      mocks.keycloak.token = 'jeton-acces';
      return true;
    });
    mocks.keycloak.updateToken.mockResolvedValue(false);
    await initAuth();
    expect(useAuth().state.profile).not.toBeNull();
    mocks.keycloak.onAuthLogout?.();
    await Promise.resolve();
    expect(useAuth().state.authenticated).toBe(false);
    expect(useAuth().state.profile).toBeNull();
  });

  test("si l'initialisation échoue, l'app s'affiche quand même en mode anonyme", async () => {
    mocks.keycloak.init.mockRejectedValue(new Error('Keycloak injoignable'));
    await initAuth();
    expect(useAuth().state.ready).toBe(true);
    expect(useAuth().state.authenticated).toBe(false);
  });

  test("une session refusée par l'API est oubliée localement, sans passer par Keycloak", async () => {
    mocks.native.value = true;
    mocks.keycloak.init.mockImplementation(async () => {
      mocks.keycloak.authenticated = true;
      mocks.keycloak.token = 'jeton-acces';
      return true;
    });
    mocks.keycloak.updateToken.mockResolvedValue(false);
    await initAuth();

    await forgetSession();

    expect(useAuth().state.authenticated).toBe(false);
    expect(useAuth().state.profile).toBeNull();
    expect(mocks.keycloak.clearToken).toHaveBeenCalledOnce();
    expect(mocks.store.clear).toHaveBeenCalled();
    expect(mocks.keycloak.logout).not.toHaveBeenCalled();
    expect(mocks.keycloak.login).not.toHaveBeenCalled();
    expect(mocks.browserOpen).not.toHaveBeenCalled();
  });
});
