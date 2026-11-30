import { beforeEach, describe, expect, test, vi } from 'vitest';

import { tokenStore } from '@/auth/tokenStore';

const storage = vi.hoisted(() => ({ get: vi.fn(), set: vi.fn(), remove: vi.fn() }));
vi.mock('@aparajita/capacitor-secure-storage', () => ({ SecureStorage: storage }));

describe('tokenStore', () => {
  beforeEach(() => vi.clearAllMocks());

  test('enregistre les jetons dans le stockage chiffré', async () => {
    await tokenStore.save({ token: 'a', refreshToken: 'r' });
    expect(storage.set).toHaveBeenCalledWith('datashare.tokens', JSON.stringify({ token: 'a', refreshToken: 'r' }));
  });

  test('relit les jetons enregistrés', async () => {
    storage.get.mockResolvedValue(JSON.stringify({ token: 'a', refreshToken: 'r', idToken: 'i' }));
    expect(await tokenStore.load()).toEqual({ token: 'a', refreshToken: 'r', idToken: 'i' });
  });

  test("ne renvoie rien si rien n'est enregistré ou si le contenu est illisible", async () => {
    storage.get.mockResolvedValue(null);
    expect(await tokenStore.load()).toBeUndefined();
    storage.get.mockResolvedValue('pas du json');
    expect(await tokenStore.load()).toBeUndefined();
  });

  test('efface les jetons à la déconnexion', async () => {
    await tokenStore.clear();
    expect(storage.remove).toHaveBeenCalledWith('datashare.tokens');
  });
});
