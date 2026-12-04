import { expect, test, type Page } from './fixtures';

const PASSWORD = 'Tr0ub4dour&Violette';
const REPORT = 'compte-rendu.txt';
const PHOTO = 'vacances.txt';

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

async function chooseFile(page: Page, name: string): Promise<void> {
  await page.getByTestId('file-picker').setInputFiles({
    name,
    mimeType: 'text/plain',
    buffer: Buffer.from('Bonjour, voici le fichier.'),
  });
  await expect(page.getByTestId('file-name')).toHaveText(name);
}

/**
 * Dépose un fichier depuis l'accueil avec ses tags. Le dernier tag reste tapé sans Entrée :
 * il est ajouté au moment de l'envoi.
 */
async function uploadWithTags(page: Page, name: string, tags: string[]): Promise<void> {
  await chooseFile(page, name);
  const input = page.getByLabel('Tags (optionnel)');
  for (const tag of tags.slice(0, -1)) {
    await input.fill(tag);
    await input.press('Enter');
    await expect(page.getByRole('button', { name: `Retirer le tag ${tag}` })).toBeVisible();
  }
  await input.fill(tags.at(-1)!);
  await page.getByRole('button', { name: 'Téléverser' }).click();
  await expect(page.getByText(/^Félicitations/)).toBeVisible();
}

async function openMyFiles(page: Page): Promise<void> {
  await page.getByRole('button', { name: 'Mon espace' }).click();
  await expect(page).toHaveURL(/\/mon-espace$/);
  await expect(page.getByRole('heading', { name: 'Mes fichiers' })).toBeVisible();
}

const row = (page: Page, name: string) => page.locator('li').filter({ hasText: name });
const tagFilter = (page: Page) => page.getByLabel('Filtrer par tag');
const chip = (page: Page, name: string, tag: string) =>
  row(page, name).getByRole('button', { name: `Filtrer sur le tag ${tag}` });

/** Ouvre la fenêtre des tags : bouton « Tags » sur ordinateur, menu « ⋮ » sur mobile. */
async function openTagsEditor(page: Page, isMobile: boolean, name: string): Promise<void> {
  if (isMobile) {
    await page.getByRole('button', { name: `Actions pour ${name}` }).click();
    await page.locator('ion-action-sheet').getByRole('button', { name: 'Modifier les tags' }).click();
  } else {
    await page.getByRole('button', { name: `Tags de ${name}` }).click();
  }
  await expect(page.locator('ion-modal').getByRole('heading', { name: `Tags de ${name}` })).toBeVisible();
}

test.describe('US08 — tags', () => {
  test('un utilisateur dépose un fichier avec des tags puis filtre Mon espace par tag', async ({ page }) => {
    await signUp(page, newEmail());
    await uploadWithTags(page, REPORT, ['Factures', '2026']);
    await page.getByRole('link', { name: 'DataShare' }).click();
    await uploadWithTags(page, PHOTO, ['Perso']);

    await openMyFiles(page);
    await expect(row(page, REPORT).getByTestId('tags').getByRole('button')).toHaveText(['2026', 'Factures']);
    await expect(row(page, PHOTO).getByTestId('tags').getByRole('button')).toHaveText(['Perso']);
    await expect(tagFilter(page).locator('option')).toHaveText(['Tous les tags', '2026', 'Factures', 'Perso']);

    // Un clic sur une pastille filtre la liste sur ce tag.
    await chip(page, REPORT, 'Factures').click();
    await expect(tagFilter(page)).toHaveValue('Factures');
    await expect(row(page, REPORT)).toBeVisible();
    await expect(row(page, PHOTO)).toHaveCount(0);

    // La liste déroulante choisit un autre tag, puis revient à tous les fichiers.
    await tagFilter(page).selectOption({ label: 'Perso' });
    await expect(row(page, PHOTO)).toBeVisible();
    await expect(row(page, REPORT)).toHaveCount(0);

    await tagFilter(page).selectOption({ label: 'Tous les tags' });
    await expect(row(page, REPORT)).toBeVisible();
    await expect(row(page, PHOTO)).toBeVisible();
  });

  test('un utilisateur modifie les tags d’un fichier et le tag retiré disparaît du filtre', async ({
    page,
    isMobile,
  }) => {
    await signUp(page, newEmail());
    await uploadWithTags(page, REPORT, ['Factures', 'Archive']);
    await page.getByRole('link', { name: 'DataShare' }).click();
    await uploadWithTags(page, PHOTO, ['Perso']);
    await openMyFiles(page);

    await chip(page, REPORT, 'Archive').click();
    await expect(tagFilter(page)).toHaveValue('Archive');
    await expect(row(page, PHOTO)).toHaveCount(0);

    await openTagsEditor(page, isMobile, REPORT);
    const modal = page.locator('ion-modal');
    await modal.getByRole('button', { name: 'Retirer le tag Archive' }).click();
    const input = modal.getByLabel('Tags', { exact: true });
    await input.fill('Urgent');
    await input.press('Enter');
    await modal.getByRole('button', { name: 'Enregistrer' }).click();
    await expect(modal).toHaveCount(0);

    // « Archive » n'existe plus : le filtre revient à « Tous les tags » au lieu d'une liste vide.
    await expect(tagFilter(page).locator('option:checked')).toHaveText('Tous les tags');
    await expect(row(page, PHOTO)).toBeVisible();
    await expect(row(page, REPORT).getByTestId('tags').getByRole('button')).toHaveText(['Factures', 'Urgent']);
    await expect(tagFilter(page).locator('option')).toHaveText(['Tous les tags', 'Factures', 'Perso', 'Urgent']);

    // Les tags sont bien enregistrés côté serveur.
    await page.reload();
    await expect(row(page, REPORT).getByTestId('tags').getByRole('button')).toHaveText(['Factures', 'Urgent']);
  });

  test('un visiteur ne voit pas le champ des tags au dépôt', async ({ page }) => {
    await page.goto('/');
    await chooseFile(page, REPORT);

    await expect(page.getByLabel('Expiration')).toBeVisible();
    await expect(page.getByLabel('Tags (optionnel)')).toHaveCount(0);
    await page.getByRole('button', { name: 'Téléverser' }).click();
    await expect(page.getByText(/^Félicitations/)).toBeVisible();
  });
});
