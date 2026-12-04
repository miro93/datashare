import type { Locator } from '@playwright/test';

import { expect, test, type Page } from './fixtures';

const PASSWORD = 'Tr0ub4dour&Violette';
const FILE_NAME = 'compte-rendu.txt';

/** Email unique par test : chaque scénario crée son propre compte. */
function newEmail(): string {
  return `e2e-${Date.now()}-${Math.random().toString(36).slice(2, 8)}@example.org`;
}

/** Crée un compte depuis l'accueil : l'utilisateur revient connecté sur DataShare. */
async function signUp(page: Page, email: string): Promise<void> {
  await page.goto('/');
  await page.getByRole('button', { name: 'Se connecter' }).click();
  await page.getByRole('link', { name: 'Créer un compte' }).click();
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Mot de passe', { exact: true }).fill(PASSWORD);
  await page.getByLabel('Vérification du mot de passe').fill(PASSWORD);
  await page.getByRole('button', { name: 'Créer mon compte' }).click();
  await expect(page.getByRole('button', { name: 'Déconnexion' })).toBeVisible();
}

/** Dépose un fichier depuis l'accueil (durée par défaut : 7 jours) et renvoie le chemin de son lien. */
async function upload(page: Page): Promise<string> {
  await page.getByTestId('file-picker').setInputFiles({
    name: FILE_NAME,
    mimeType: 'text/plain',
    buffer: Buffer.from('Bonjour, voici le compte rendu.'),
  });
  await page.getByRole('button', { name: 'Téléverser' }).click();
  await expect(page.getByText(/^Félicitations/)).toBeVisible();
  const link = await page
    .getByRole('link')
    .filter({ hasText: /^https?:\/\// })
    .textContent();
  return new URL(link!).pathname;
}

async function openMyFiles(page: Page): Promise<void> {
  await page.getByRole('button', { name: 'Mon espace' }).click();
  await expect(page).toHaveURL(/\/mon-espace$/);
  await expect(page.getByRole('heading', { name: 'Mes fichiers' })).toBeVisible();
}

const row = (page: Page) => page.locator('li').filter({ hasText: FILE_NAME });

/**
 * Lance une action sur la ligne du fichier : boutons de la ligne sur ordinateur,
 * menu « ⋮ » sur mobile.
 */
async function rowAction(page: Page, isMobile: boolean, action: 'Accéder' | 'Supprimer'): Promise<void> {
  if (isMobile) {
    await page.getByRole('button', { name: `Actions pour ${FILE_NAME}` }).click();
    await page.locator('ion-action-sheet').getByRole('button', { name: action }).click();
  } else if (action === 'Accéder') {
    await page.getByRole('link', { name: `Accéder à ${FILE_NAME}` }).click();
  } else {
    await page.getByRole('button', { name: `Supprimer ${FILE_NAME}` }).click();
  }
}

type Box = { x: number; y: number; width: number; height: number };

/** Rectangle occupé par le texte d'un élément, débordement compris (la boîte de l'élément peut être plus étroite). */
async function textBox(locator: Locator): Promise<Box> {
  return locator.evaluate((element) => {
    const range = document.createRange();
    range.selectNodeContents(element);
    const { x, y, width, height } = range.getBoundingClientRect();
    return { x, y, width, height };
  });
}

const intersects = (a: Box, b: Box) =>
  a.x < b.x + b.width && b.x < a.x + a.width && a.y < b.y + b.height && b.y < a.y + a.height;

/** Bouton de la boîte de confirmation de suppression. */
const confirmation = (page: Page, name: 'Annuler' | 'Supprimer') =>
  page.locator('ion-alert').getByRole('button', { name });

test.describe('US05 — Mon espace', () => {
  test('un utilisateur retrouve son dépôt dans Mon espace, l’ouvre puis le supprime', async ({ page, isMobile }) => {
    await signUp(page, newEmail());
    const link = await upload(page);

    await openMyFiles(page);
    await expect(row(page)).toBeVisible();
    await expect(row(page).getByTestId('file-meta')).toContainText('expire dans 7 jours');

    await rowAction(page, isMobile, 'Accéder');
    await expect(page).toHaveURL(new RegExp(`${link}$`));
    await expect(page.getByRole('heading', { name: 'Télécharger un fichier' })).toBeVisible();
    // Ionic ignore un retour arrière pendant l'animation d'arrivée : on attend que Mon espace soit masqué.
    await expect(page.getByRole('heading', { name: 'Mes fichiers' })).toBeHidden();

    await page.goBack();
    await expect(page).toHaveURL(/\/mon-espace$/);
    await expect(row(page)).toBeVisible();

    if (isMobile) {
      // Le menu ☰ s'ouvre encore après un aller-retour vers une autre page.
      await page.getByRole('button', { name: 'Ouvrir le menu' }).click();
      await expect(page.getByRole('button', { name: 'Fermer le menu' })).toBeVisible();
      await page.getByRole('button', { name: 'Fermer le menu' }).click();
      await expect(page.getByRole('button', { name: 'Fermer le menu' })).toBeHidden();
    }

    await rowAction(page, isMobile, 'Supprimer');
    await confirmation(page, 'Supprimer').click();
    await expect(page.getByText('Aucun fichier actif')).toBeVisible();
    await expect(row(page)).toHaveCount(0);

    await page.goto(link);
    await expect(page.getByRole('alert')).toHaveText("Ce lien de téléchargement n'existe pas.");
  });

  test('un visiteur qui ouvre /mon-espace se connecte puis y revient', async ({ page }) => {
    const email = newEmail();
    await signUp(page, email);
    await page.getByRole('button', { name: 'Déconnexion' }).click();
    await expect(page.getByRole('button', { name: 'Se connecter' })).toBeVisible();

    await page.goto('/mon-espace');
    await expect(page.getByRole('heading', { name: 'Connexion' })).toBeVisible();
    await page.getByLabel('Email').fill(email);
    await page.getByLabel('Mot de passe').fill(PASSWORD);
    await page.getByRole('button', { name: 'Connexion' }).click();

    await expect(page.getByRole('heading', { name: 'Mes fichiers' })).toBeVisible();
    // Le retour de Keycloak garde ses paramètres après « # » : seul le chemin compte ici.
    expect(new URL(page.url()).pathname).toBe('/mon-espace');
    await expect(page.getByText('Aucun fichier actif')).toBeVisible();
  });

  test('annuler la confirmation garde le fichier', async ({ page, isMobile }) => {
    await signUp(page, newEmail());
    await upload(page);
    await openMyFiles(page);

    await rowAction(page, isMobile, 'Supprimer');
    await confirmation(page, 'Annuler').click();
    await expect(page.locator('ion-alert')).toHaveCount(0);
    await expect(row(page)).toBeVisible();

    // Rien n'a été supprimé côté serveur : le fichier est toujours là après un rechargement.
    await page.reload();
    await expect(row(page)).toBeVisible();
  });

  test('sur mobile, « Mon espace » ne recouvre pas le logo', async ({ page, isMobile }) => {
    test.skip(!isMobile, "Sur ordinateur, l'en-tête a toute la place nécessaire.");
    await signUp(page, newEmail());

    const brand = page.getByRole('link', { name: 'DataShare' });
    const space = page.getByRole('button', { name: 'Mon espace' });
    await expect(space).toBeVisible();

    const brandBox = await brand.boundingBox();
    const spaceBox = await space.boundingBox();
    expect(intersects(brandBox!, spaceBox!)).toBe(false);
    // Le texte du logo peut déborder de sa boîte : il ne doit pas non plus passer sous le bouton.
    expect(intersects(await textBox(brand), spaceBox!)).toBe(false);
  });
});
