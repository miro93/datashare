import { expect, type Page } from './fixtures';

/** Mot de passe des comptes de test, conforme à la politique du realm. */
export const PASSWORD = 'Tr0ub4dour&Violette';

/** Email unique par test : chaque scénario crée son propre compte. */
export function newEmail(): string {
  return `e2e-${Date.now()}-${Math.random().toString(36).slice(2, 8)}@example.org`;
}

/** Crée un compte depuis l'accueil : l'utilisateur revient connecté sur DataShare. */
export async function signUp(page: Page, email: string): Promise<void> {
  await page.goto('/');
  await page.getByRole('button', { name: 'Se connecter' }).click();
  await page.getByRole('link', { name: 'Créer un compte' }).click();
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Mot de passe', { exact: true }).fill(PASSWORD);
  await page.getByLabel('Vérification du mot de passe').fill(PASSWORD);
  await page.getByRole('button', { name: 'Créer mon compte' }).click();
  await expect(page.getByRole('button', { name: 'Déconnexion' })).toBeVisible();
}
