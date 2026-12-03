import { expect, test, type Page } from './fixtures';

const CONTENT = 'Bonjour, voici le compte rendu.';

/** Fichier de test antivirus EICAR, assemblé à l'exécution pour ne pas versionner la chaîne. */
const EICAR = ['X5O!P%@AP[4\\PZX54(P^)7CC)7}$', 'EICAR-STANDARD-ANTIVIRUS-TEST-FILE!$H+H*'].join('');

async function choose(page: Page, name: string, content: string): Promise<void> {
  await page.goto('/');
  await page.getByTestId('file-picker').setInputFiles({ name, mimeType: 'text/plain', buffer: Buffer.from(content) });
}

test.describe('US01 — dépôt de fichier', () => {
  test('un visiteur dépose un fichier puis le télécharge par le lien obtenu', async ({ page }) => {
    await choose(page, 'compte-rendu.txt', CONTENT);

    await expect(page.getByRole('heading', { name: 'Ajouter un fichier' })).toBeVisible();
    await expect(page.getByTestId('file-name')).toHaveText('compte-rendu.txt');
    await page.getByLabel('Expiration').selectOption({ label: '3 jours' });
    await page.getByRole('button', { name: 'Téléverser' }).click();

    await expect(page.getByText('Félicitations, ton fichier sera conservé chez nous pendant 3 jours !')).toBeVisible();
    const link = await page
      .getByRole('link')
      .filter({ hasText: /^https?:\/\// })
      .textContent();
    expect(link).toMatch(/\/[A-Za-z0-9_-]{22}$/);

    await page.goto(new URL(link!).pathname);
    await expect(page.getByTestId('file-name')).toHaveText('compte-rendu.txt');
    await expect(page.getByText('Ce fichier expirera dans 3 jours.')).toBeVisible();
  });

  test("après un dépôt, le logo ramène à l'accueil pour un nouveau fichier", async ({ page }) => {
    await choose(page, 'compte-rendu.txt', CONTENT);
    await page.getByRole('button', { name: 'Téléverser' }).click();
    await expect(page.getByText(/^Félicitations/)).toBeVisible();

    await page.getByRole('link', { name: 'DataShare' }).click();

    await expect(page.getByRole('heading', { name: 'Tu veux partager un fichier ?' })).toBeVisible();
    await page.getByTestId('file-picker').setInputFiles({
      name: 'autre.txt',
      mimeType: 'text/plain',
      buffer: Buffer.from('Un autre fichier.'),
    });
    await expect(page.getByTestId('file-name')).toHaveText('autre.txt');
  });

  test("un fichier de plus de 1 Go est bloqué avant l'envoi", async ({ page }) => {
    const uploads: string[] = [];
    page.on('request', (request) => {
      if (request.method() === 'POST' && request.url().includes('/api/v1/files')) uploads.push(request.url());
    });
    await page.goto('/');

    // Impossible de générer 1 Go dans le navigateur : on choisit un petit fichier dont la taille
    // annoncée dépasse la limite, comme le ferait un vrai fichier trop gros.
    await page.getByTestId('file-picker').evaluate((input: HTMLInputElement) => {
      const file = new File(['x'], 'film.mp4', { type: 'video/mp4' });
      Object.defineProperty(file, 'size', { value: 1024 ** 3 + 1 });
      Object.defineProperty(input, 'files', { value: [file], configurable: true });
      input.dispatchEvent(new Event('change'));
    });

    await expect(page.getByText('La taille des fichiers est limitée à 1 Go')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Téléverser' })).toBeDisabled();
    expect(uploads).toHaveLength(0);
  });

  test("un fichier infecté est refusé par l'antivirus", async ({ page }) => {
    await choose(page, 'eicar.txt', EICAR);

    await page.getByRole('button', { name: 'Téléverser' }).click();

    await expect(page.getByRole('alert')).toHaveText("Ce fichier a été bloqué par l'antivirus.");
  });
});
