import { expect, test, type Page } from '@playwright/test';

const PASSWORD = 'Tr0ub4dour&Violette';

/** Email unique par test : chaque scénario crée son propre compte. */
function newEmail(): string {
  return `e2e-${Date.now()}-${Math.random().toString(36).slice(2, 8)}@example.org`;
}

async function openRegistration(page: Page): Promise<void> {
  await page.goto('/');
  await page.getByRole('button', { name: 'Se connecter' }).click();
  await expect(page.getByRole('heading', { name: 'Connexion' })).toBeVisible();
  await page.getByRole('link', { name: 'Créer un compte' }).click();
  await expect(page.getByRole('heading', { name: 'Créer un compte' })).toBeVisible();
}

async function register(page: Page, email: string, password: string, confirmation = password): Promise<void> {
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Mot de passe', { exact: true }).fill(password);
  await page.getByLabel('Vérification du mot de passe').fill(confirmation);
  await page.getByRole('button', { name: 'Créer mon compte' }).click();
}

test.describe('US03 — création de compte', () => {
  test('un visiteur crée son compte et arrive connecté sur DataShare', async ({ page }) => {
    const email = newEmail();
    await openRegistration(page);
    await register(page, email, PASSWORD);

    await expect(page.getByRole('button', { name: 'Déconnexion' })).toBeVisible();
    // L'email affiché vient de GET /api/v1/me : le JWT émis par Keycloak est accepté par l'API.
    await expect(page.getByTestId('user-email')).toHaveText(email);
  });

  test('un mot de passe trop faible est refusé avec un message', async ({ page }) => {
    await openRegistration(page);
    await register(page, newEmail(), 'abcdefgh');
    await expect(page.getByRole('alert')).toContainText(/mot de passe/i);
    await expect(page.getByRole('heading', { name: 'Créer un compte' })).toBeVisible();
  });

  test('un mot de passe très courant est refusé (liste noire)', async ({ page }) => {
    await openRegistration(page);
    await register(page, newEmail(), 'P@ssw0rd');
    await expect(page.getByRole('alert')).toContainText(/mot de passe/i);
  });

  test('deux mots de passe différents sont refusés', async ({ page }) => {
    await openRegistration(page);
    await register(page, newEmail(), PASSWORD, `${PASSWORD}x`);
    await expect(page.getByRole('alert')).toBeVisible();
    await expect(page.getByRole('heading', { name: 'Créer un compte' })).toBeVisible();
  });

  test('un email déjà utilisé est refusé', async ({ page, browser }) => {
    const email = newEmail();
    await openRegistration(page);
    await register(page, email, PASSWORD);
    await expect(page.getByRole('button', { name: 'Déconnexion' })).toBeVisible();

    const other = await browser.newContext({ ignoreHTTPSErrors: true });
    const second = await other.newPage();
    await openRegistration(second);
    await register(second, email, PASSWORD);
    await expect(second.getByRole('alert')).toBeVisible();
    await expect(second.getByRole('heading', { name: 'Créer un compte' })).toBeVisible();
    await other.close();
  });
});

test.describe('US04 — connexion', () => {
  test('un utilisateur se déconnecte puis se reconnecte avec ses identifiants', async ({ page, isMobile }) => {
    const email = newEmail();
    await openRegistration(page);
    await register(page, email, PASSWORD);
    await expect(page.getByRole('button', { name: 'Déconnexion' })).toBeVisible();

    await page.getByRole('button', { name: 'Déconnexion' }).click();
    await expect(page.getByRole('button', { name: 'Se connecter' })).toBeVisible();

    await page.getByRole('button', { name: 'Se connecter' }).click();
    await page.getByLabel('Email').fill(email);
    await page.getByLabel('Mot de passe').fill(PASSWORD);
    await page.getByRole('button', { name: 'Connexion' }).click();

    await expect(page.getByRole('button', { name: 'Déconnexion' })).toBeVisible();
    // L'email affiché vient de GET /api/v1/me : le JWT émis par Keycloak est accepté par l'API.
    // (Masqué sur mobile faute de place : on le lit alors dans le DOM.)
    const shownEmail = page.getByTestId('user-email');
    if (isMobile) {
      await expect(shownEmail).toHaveText(email);
    } else {
      await expect(shownEmail).toBeVisible();
      await expect(shownEmail).toHaveText(email);
    }
  });

  test('la session est retrouvée après un rechargement de la page', async ({ page }) => {
    await openRegistration(page);
    await register(page, newEmail(), PASSWORD);
    await expect(page.getByRole('button', { name: 'Déconnexion' })).toBeVisible();

    await page.reload();
    await expect(page.getByRole('button', { name: 'Déconnexion' })).toBeVisible();
  });

  test('un mauvais mot de passe est refusé avec un message', async ({ page }) => {
    await page.goto('/');
    await page.getByRole('button', { name: 'Se connecter' }).click();
    await page.getByLabel('Email').fill('inconnu@example.org');
    await page.getByLabel('Mot de passe').fill('MauvaisMotDePasse1!');
    await page.getByRole('button', { name: 'Connexion' }).click();
    await expect(page.getByRole('alert')).toBeVisible();
    await expect(page.getByRole('heading', { name: 'Connexion' })).toBeVisible();
  });

  test("l'API refuse une requête sans jeton", async ({ request }) => {
    const response = await request.get('/api/v1/me');
    expect(response.status()).toBe(401);
  });
});
