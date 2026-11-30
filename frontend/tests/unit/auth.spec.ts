import { beforeEach, describe, expect, test, vi } from 'vitest';

import { getAccessToken, initAuth, login, useAuth } from '@/auth/auth';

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
  };
  return {
    keycloak,
    native: { value: false },
    browserOpen: vi.fn(),
    store: { load: vi.fn(), save: vi.fn(), clear: vi.fn() },
  };
});

vi.mock('keycloak-js', () => ({
  default: function Keycloak() {
    return mocks.keycloak;
  },
}));
vi.mock('@capacitor/core', () => ({ Capacitor: { isNativePlatform: () => mocks.native.value } }));
vi.mock('@capacitor/app', () => ({ App: { addListener: vi.fn() } }));
vi.mock('@capacitor/browser', () => ({ Browser: { open: mocks.browserOpen, close: vi.fn() } }));
vi.mock('@/auth/tokenStore', () => ({ tokenStore: mocks.store }));

const profile = { id: 'b2c7…', email: 'claire@example.org', hasAvatar: false };

describe('auth', () => {
  beforeEach(() => {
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
});
