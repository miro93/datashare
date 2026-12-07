import { beforeEach, describe, expect, test, vi } from 'vitest';

import router from '@/router';

const mocks = vi.hoisted(() => ({
  state: { ready: true, authenticated: false },
  login: vi.fn(async () => undefined),
  native: { value: false },
}));

vi.mock('@/auth/auth', async () => {
  const { reactive: r } = await import('vue');
  return {
    useAuth: () => ({ state: r(mocks.state) }),
    login: mocks.login,
    whenAuthReady: () => Promise.resolve(),
  };
});
vi.mock('@capacitor/core', () => ({ Capacitor: { isNativePlatform: () => mocks.native.value } }));
vi.mock('@/views/HomePage.vue', () => ({ default: { template: '<div />' } }));
vi.mock('@/views/DownloadPage.vue', () => ({ default: { template: '<div />' } }));
vi.mock('@/views/MyFilesPage.vue', () => ({ default: { template: '<div />' } }));

describe('router', () => {
  beforeEach(async () => {
    mocks.login.mockClear();
    mocks.native.value = false;
    mocks.state.authenticated = false;
    await router.push('/');
  });

  test('un visiteur déconnecté sur le web est envoyé vers Keycloak pour /mon-espace', async () => {
    await router.push('/mon-espace');
    expect(mocks.login).toHaveBeenCalledWith('/mon-espace');
    expect(router.currentRoute.value.fullPath).toBe('/');
  });

  test('un visiteur déconnecté sur une app native se connecte en gardant la page demandée', async () => {
    // Issue #24 : la connexion s'ouvre dans le navigateur du système ; l'app reste sur l'accueil
    // en attendant, et reviendra sur /mon-espace (voir auth.ts).
    mocks.native.value = true;
    await router.push('/mon-espace');
    expect(mocks.login).toHaveBeenCalledWith('/mon-espace');
    expect(router.currentRoute.value.fullPath).toBe('/');
  });

  test('un utilisateur connecté ouvre /mon-espace', async () => {
    mocks.state.authenticated = true;
    await router.push('/mon-espace');
    expect(mocks.login).not.toHaveBeenCalled();
    expect(router.currentRoute.value.fullPath).toBe('/mon-espace');
  });

  test("reste sur l'accueil quand Keycloak ne peut pas être ouvert", async () => {
    mocks.login.mockRejectedValueOnce(new Error('Keycloak injoignable'));
    await router.push('/mon-espace');
    expect(mocks.login).toHaveBeenCalledWith('/mon-espace');
    expect(router.currentRoute.value.fullPath).toBe('/');
  });
});
