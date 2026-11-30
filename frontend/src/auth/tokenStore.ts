import { SecureStorage } from '@aparajita/capacitor-secure-storage';

export interface StoredTokens {
  token: string;
  refreshToken: string;
  idToken?: string;
}

const KEY = 'datashare.tokens';

/**
 * Jetons conservés entre deux lancements des apps natives, dans le stockage chiffré du système
 * (Keychain sur iOS, Keystore sur Android). Jamais utilisé sur le web, où les jetons restent
 * en mémoire.
 */
export const tokenStore = {
  async load(): Promise<StoredTokens | undefined> {
    const value = await SecureStorage.get(KEY);
    if (typeof value !== 'string') return undefined;
    try {
      return JSON.parse(value) as StoredTokens;
    } catch {
      return undefined;
    }
  },
  async save(tokens: StoredTokens): Promise<void> {
    await SecureStorage.set(KEY, JSON.stringify(tokens));
  },
  async clear(): Promise<void> {
    await SecureStorage.remove(KEY);
  },
};
