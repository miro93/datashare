import { expect, test, type Page } from './fixtures';

const CONTENT = 'Bonjour, voici le compte rendu.';

/** Dépose un fichier par l'API (dépôt anonyme) et renvoie le chemin de son lien de téléchargement. */
async function upload(page: Page, options: { password?: string } = {}): Promise<string> {
  const response = await page.request.post('/api/v1/files', {
    multipart: {
      file: { name: 'compte-rendu.txt', mimeType: 'text/plain', buffer: Buffer.from(CONTENT) },
      ...(options.password ? { password: options.password } : {}),
    },
  });
  expect(response.status()).toBe(201);
  const { token } = (await response.json()) as { token: string };
  return `/${token}`;
}

async function downloadedText(page: Page): Promise<string> {
  const [download] = await Promise.all([
    page.waitForEvent('download'),
    page.getByRole('button', { name: 'Télécharger' }).click(),
  ]);
  expect(download.suggestedFilename()).toBe('compte-rendu.txt');
  const stream = await download.createReadStream();
  const chunks: Buffer[] = [];
  for await (const chunk of stream) chunks.push(chunk as Buffer);
  return Buffer.concat(chunks).toString('utf8');
}

test.describe('US02 — téléchargement via lien', () => {
  test('un destinataire voit les métadonnées puis télécharge le fichier', async ({ page }) => {
    await page.goto(await upload(page));

    await expect(page.getByRole('heading', { name: 'Télécharger un fichier' })).toBeVisible();
    await expect(page.getByTestId('file-name')).toHaveText('compte-rendu.txt');
    await expect(page.getByTestId('file-size')).toHaveText('31 o');
    await expect(page.getByText('Ce fichier expirera dans 7 jours.')).toBeVisible();

    expect(await downloadedText(page)).toBe(CONTENT);
  });

  test('un fichier protégé exige son mot de passe', async ({ page }) => {
    await page.goto(await upload(page, { password: 'secret123' }));

    const button = page.getByRole('button', { name: 'Télécharger' });
    await expect(button).toBeDisabled();

    await page.getByLabel('Mot de passe').fill('mauvais1');
    await button.click();
    await expect(page.getByRole('alert')).toHaveText('Mot de passe incorrect.');

    await page.getByLabel('Mot de passe').fill('secret123');
    expect(await downloadedText(page)).toBe(CONTENT);
  });

  test('un lien inconnu affiche une erreur explicite', async ({ page }) => {
    await page.goto('/AAAAAAAAAAAAAAAAAAAAAA');

    await expect(page.getByRole('alert')).toHaveText("Ce lien de téléchargement n'existe pas.");
    await expect(page.getByRole('button', { name: 'Télécharger' })).toHaveCount(0);
  });
});
