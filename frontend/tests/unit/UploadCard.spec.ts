import { enableAutoUnmount, flushPromises, mount, type VueWrapper } from '@vue/test-utils';
import { afterEach, beforeEach, describe, expect, test, vi } from 'vitest';

import { UploadError, type FileCreated, type UploadErrorKind } from '@/api/uploads';
import UploadCard from '@/components/UploadCard.vue';
import { MAX_UPLOAD_BYTES } from '@/utils/format';

const api = vi.hoisted(() => ({ uploadFile: vi.fn() }));
vi.mock('@/api/uploads', async (importOriginal) => ({ ...(await importOriginal<object>()), ...api }));

const auth = vi.hoisted(() => ({ state: { ready: true, authenticated: false } }));
vi.mock('@/auth/auth', async () => {
  const { reactive } = await import('vue');
  auth.state = reactive(auth.state);
  return { useAuth: () => ({ state: auth.state }) };
});

const native = vi.hoisted(() => ({ isNative: false, write: vi.fn() }));
vi.mock('@capacitor/core', () => ({ Capacitor: { isNativePlatform: () => native.isNative } }));
vi.mock('@capacitor/clipboard', () => ({ Clipboard: { write: native.write } }));

const CREATED: FileCreated = {
  token: 'Xk3f9aQ2LmZp7RtVw0YbNg',
  downloadUrl: 'https://datashare.test/Xk3f9aQ2LmZp7RtVw0YbNg',
  name: 'IMG_9210.jpg',
  size: 2_726_298,
  expiresAt: '2026-12-06T10:00:00Z',
};

/** Envoi piloté par le test : il se termine quand le test le décide. */
interface PendingUpload {
  resolve: (created: FileCreated) => void;
  reject: (error: unknown) => void;
  progress: (percent: number) => void;
  abort: ReturnType<typeof vi.fn>;
}

let pending: PendingUpload;

function file(size = 2_726_298, name = 'IMG_9210.jpg'): File {
  const f = new File(['x'], name, { type: 'image/jpeg' });
  Object.defineProperty(f, 'size', { value: size });
  return f;
}

const mountCard = (f = file()) => mount(UploadCard, { props: { file: f } });
const submitButton = (wrapper: VueWrapper) => wrapper.get('button[type="submit"]');

async function submit(wrapper: VueWrapper): Promise<void> {
  await wrapper.get('form').trigger('submit');
  await flushPromises();
}

beforeEach(() => {
  auth.state.authenticated = false;
  api.uploadFile.mockReset();
  api.uploadFile.mockImplementation((_file: File, _options: unknown, onProgress: (percent: number) => void) => {
    const abort = vi.fn();
    const promise = new Promise<FileCreated>((resolve, reject) => {
      pending = { resolve, reject, progress: onProgress, abort };
    });
    return { promise, abort };
  });
});

// Démonte chaque carte : un envoi resté en cours garderait son écouteur beforeunload.
enableAutoUnmount(afterEach);

afterEach(() => {
  vi.useRealTimers();
  native.isNative = false;
  native.write.mockReset();
});

describe('UploadCard', () => {
  test('affiche le nom et la taille du fichier', () => {
    const wrapper = mountCard();

    expect(wrapper.get('h1').text()).toBe('Ajouter un fichier');
    expect(wrapper.get('[data-testid="file-name"]').text()).toBe('IMG_9210.jpg');
    expect(wrapper.get('[data-testid="file-name"]').attributes('title')).toBe('IMG_9210.jpg');
    expect(wrapper.get('[data-testid="file-size"]').text()).toBe('2,6 Mo');
  });

  test('présélectionne « Une semaine » et propose les 7 durées', () => {
    const wrapper = mountCard();
    const options = wrapper.findAll('select option');

    expect(options.map((o) => o.text())).toEqual([
      'Une journée',
      '2 jours',
      '3 jours',
      '4 jours',
      '5 jours',
      '6 jours',
      'Une semaine',
    ]);
    expect((wrapper.get('select').element as HTMLSelectElement).value).toBe('7');
  });

  test('bloque un fichier de plus de 1 Go', async () => {
    const wrapper = mountCard(file(MAX_UPLOAD_BYTES + 1));

    expect(wrapper.text()).toContain('La taille des fichiers est limitée à 1 Go');
    expect(wrapper.get('[data-testid="file-size"]').classes()).toContain('ds-file__size--error');
    expect(submitButton(wrapper).attributes('disabled')).toBeDefined();
    await submit(wrapper);
    expect(api.uploadFile).not.toHaveBeenCalled();
  });

  test('accepte un fichier de exactement 1 Go', () => {
    const wrapper = mountCard(file(MAX_UPLOAD_BYTES));

    expect(submitButton(wrapper).attributes('disabled')).toBeUndefined();
  });

  test('bloque un fichier vide', () => {
    const wrapper = mountCard(file(0));

    expect(wrapper.get('[role="alert"]').text()).toBe('Ce fichier est vide.');
    expect(submitButton(wrapper).attributes('disabled')).toBeDefined();
  });

  test.each([
    ['court', 5],
    ['x'.repeat(73), 73],
  ])('refuse un mot de passe de %s caractères', async (password) => {
    const wrapper = mountCard();

    await wrapper.get('input[type="password"]').setValue(password);
    await submit(wrapper);

    expect(api.uploadFile).not.toHaveBeenCalled();
    expect(wrapper.get('#upload-password-error').text()).toBe(
      'Le mot de passe doit contenir entre 6 et 72 caractères.',
    );
  });

  test('envoie sans mot de passe quand le champ est vide', async () => {
    const f = file();
    const wrapper = mountCard(f);

    await submit(wrapper);

    expect(api.uploadFile).toHaveBeenCalledWith(f, { expiresInDays: 7 }, expect.any(Function));
  });

  test('envoie le mot de passe et la durée choisie', async () => {
    const f = file();
    const wrapper = mountCard(f);

    await wrapper.get('input[type="password"]').setValue('secret123');
    await wrapper.get('select').setValue('3');
    await submit(wrapper);

    expect(api.uploadFile).toHaveBeenCalledWith(f, { password: 'secret123', expiresInDays: 3 }, expect.any(Function));
  });

  test("n'envoie qu'une fois sur un double clic", async () => {
    const wrapper = mountCard();

    await wrapper.get('form').trigger('submit');
    await wrapper.get('form').trigger('submit');
    await flushPromises();

    expect(api.uploadFile).toHaveBeenCalledTimes(1);
  });

  test("affiche la progression pendant l'envoi et désactive le formulaire", async () => {
    const wrapper = mountCard();
    await submit(wrapper);

    pending.progress(40);
    await flushPromises();

    expect((wrapper.get('progress').element as HTMLProgressElement).value).toBe(40);
    expect(wrapper.text()).toContain('40 %');
    expect(wrapper.get('input[type="password"]').attributes('disabled')).toBeDefined();
    expect(wrapper.get('select').attributes('disabled')).toBeDefined();
    expect(wrapper.get('[data-testid="change-file"]').attributes('disabled')).toBeDefined();
    expect(submitButton(wrapper).attributes('disabled')).toBeDefined();
  });

  test('affiche le lien et la durée après succès', async () => {
    const wrapper = mountCard();
    await wrapper.get('select').setValue('3');
    await submit(wrapper);

    pending.resolve(CREATED);
    await flushPromises();

    expect(wrapper.text()).toContain('Félicitations, ton fichier sera conservé chez nous pendant 3 jours !');
    const link = wrapper.get('a');
    expect(link.text()).toBe(CREATED.downloadUrl);
    expect(link.attributes('href')).toBe(CREATED.downloadUrl);
    expect(wrapper.find('form').exists()).toBe(false);
  });

  test('copie le lien', async () => {
    vi.useFakeTimers();
    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.defineProperty(navigator, 'clipboard', { value: { writeText }, configurable: true });
    const wrapper = mountCard();
    await submit(wrapper);
    pending.resolve(CREATED);
    await flushPromises();

    await wrapper.get('[data-testid="copy-link"]').trigger('click');
    await flushPromises();

    expect(writeText).toHaveBeenCalledWith(CREATED.downloadUrl);
    expect(wrapper.get('[data-testid="copy-link"]').text()).toBe('Lien copié');
    vi.advanceTimersByTime(2000);
    await flushPromises();
    expect(wrapper.get('[data-testid="copy-link"]').text()).toBe('Copier le lien');
  });

  test("dans l'app native, copie le lien avec le presse-papiers du système", async () => {
    native.isNative = true;
    native.write.mockResolvedValue(undefined);
    const writeText = vi.fn();
    Object.defineProperty(navigator, 'clipboard', { value: { writeText }, configurable: true });
    const wrapper = mountCard();
    await submit(wrapper);
    pending.resolve(CREATED);
    await flushPromises();

    await wrapper.get('[data-testid="copy-link"]').trigger('click');
    await flushPromises();

    expect(native.write).toHaveBeenCalledWith({ string: CREATED.downloadUrl });
    expect(writeText).not.toHaveBeenCalled();
    expect(wrapper.get('[data-testid="copy-link"]').text()).toBe('Lien copié');
  });

  test.each([
    ['refusée', { writeText: vi.fn().mockRejectedValue(new DOMException('refus', 'NotAllowedError')) }],
    ['indisponible', undefined],
  ])('une copie %s invite à copier le lien à la main', async (_case, clipboard) => {
    Object.defineProperty(navigator, 'clipboard', { value: clipboard, configurable: true });
    const wrapper = mountCard();
    await submit(wrapper);
    pending.resolve(CREATED);
    await flushPromises();

    await wrapper.get('[data-testid="copy-link"]').trigger('click');
    await flushPromises();

    expect(wrapper.get('[role="alert"]').text()).toBe('Copie impossible : sélectionnez le lien pour le copier.');
    expect(wrapper.get('[data-testid="copy-link"]').text()).toBe('Copier le lien');
  });

  test.each<[UploadErrorKind, number | undefined, string]>([
    ['too-large', undefined, 'La taille des fichiers est limitée à 1 Go.'],
    ['forbidden-type', undefined, "Ce type de fichier n'est pas autorisé."],
    ['infected', undefined, "Ce fichier a été bloqué par l'antivirus."],
    ['antivirus-down', undefined, "L'analyse antivirus est indisponible. Réessayez dans quelques instants."],
    ['too-many-uploads', 120, 'Trop de dépôts. Réessayez dans 2 minutes.'],
    ['session-expired', undefined, 'Votre session a expiré. Reconnectez-vous puis réessayez.'],
    ['failed', undefined, "Le fichier n'a pas pu être envoyé. Réessayez dans quelques instants."],
  ])('affiche le refus « %s » et garde le formulaire', async (kind, retryAfter, message) => {
    const wrapper = mountCard();
    await wrapper.get('input[type="password"]').setValue('secret123');
    await submit(wrapper);

    pending.reject(new UploadError(kind, retryAfter));
    await flushPromises();

    expect(wrapper.get('[role="alert"]').text()).toBe(message);
    expect((wrapper.get('input[type="password"]').element as HTMLInputElement).value).toBe('secret123');
  });

  test('une coupure réseau retire la progression et permet de réessayer', async () => {
    const wrapper = mountCard();
    await submit(wrapper);
    pending.progress(60);
    pending.reject(new UploadError('failed'));
    await flushPromises();

    expect(wrapper.find('progress').exists()).toBe(false);
    expect(submitButton(wrapper).attributes('disabled')).toBeUndefined();
    await submit(wrapper);
    expect(api.uploadFile).toHaveBeenCalledTimes(2);
    expect(wrapper.find('[role="alert"]').exists()).toBe(false);
  });

  test("annule l'envoi quand le composant est démonté", async () => {
    const wrapper = mountCard();
    await submit(wrapper);
    const { abort } = pending;

    wrapper.unmount();

    expect(abort).toHaveBeenCalled();
  });

  test("une annulation n'affiche aucune alerte", async () => {
    const wrapper = mountCard();
    await submit(wrapper);

    pending.reject(new DOMException('Envoi annulé', 'AbortError'));
    await flushPromises();

    expect(wrapper.find('[role="alert"]').exists()).toBe(false);
  });

  test('émet change sur « Changer »', async () => {
    const wrapper = mountCard();

    await wrapper.get('[data-testid="change-file"]').trigger('click');

    expect(wrapper.emitted('change')).toHaveLength(1);
  });

  test("un nouveau fichier efface l'erreur précédente", async () => {
    const wrapper = mountCard();
    await submit(wrapper);
    pending.reject(new UploadError('infected'));
    await flushPromises();

    await wrapper.setProps({ file: file(1000, 'autre.txt') });

    expect(wrapper.find('[role="alert"]').exists()).toBe(false);
    expect(wrapper.get('[data-testid="file-name"]').text()).toBe('autre.txt');
  });

  test("un nouveau fichier efface aussi l'erreur de mot de passe", async () => {
    // Issue #17.
    const wrapper = mountCard();
    await wrapper.get('input[type="password"]').setValue('abc');
    await submit(wrapper);
    expect(wrapper.find('#upload-password-error').exists()).toBe(true);

    await wrapper.setProps({ file: file(1000, 'autre.txt') });

    expect(wrapper.find('#upload-password-error').exists()).toBe(false);
  });

  test("à 100 %, annonce l'analyse du fichier avec une barre sans pourcentage", async () => {
    // Issue #15 : le serveur enregistre et analyse le fichier après l'envoi.
    const wrapper = mountCard();
    await submit(wrapper);

    pending.progress(100);
    await flushPromises();

    expect(wrapper.text()).toContain('Analyse du fichier…');
    expect(wrapper.text()).not.toContain('Envoi…');
    expect(wrapper.get('progress').attributes('value')).toBeUndefined();
    expect(wrapper.get('progress').attributes('aria-label')).toBe('Analyse du fichier');
  });

  describe('quitter la page pendant un envoi', () => {
    const leave = () => {
      const event = new Event('beforeunload', { cancelable: true });
      window.dispatchEvent(event);
      return event.defaultPrevented;
    };

    test("demande confirmation pendant l'envoi", async () => {
      // Issue #16 : un envoi de 1 Go serait perdu sans prévenir.
      const wrapper = mountCard();
      expect(leave()).toBe(false);

      await submit(wrapper);

      expect(leave()).toBe(true);
    });

    test('ne demande plus rien après la réussite', async () => {
      const wrapper = mountCard();
      await submit(wrapper);
      pending.resolve(CREATED);
      await flushPromises();

      expect(leave()).toBe(false);
    });

    test('ne demande plus rien après une erreur ou quand la carte disparaît', async () => {
      const wrapper = mountCard();
      await submit(wrapper);
      pending.reject(new UploadError('failed'));
      await flushPromises();
      expect(leave()).toBe(false);

      await submit(wrapper);
      wrapper.unmount();
      expect(leave()).toBe(false);
    });
  });
  describe('tags', () => {
    const tagField = (wrapper: VueWrapper) => wrapper.find('input[type="text"]');

    test('affiche « Tags (optionnel) » seulement pour un utilisateur connecté', async () => {
      const wrapper = mountCard();
      expect(wrapper.text()).not.toContain('Tags (optionnel)');

      auth.state.authenticated = true;
      await flushPromises();

      expect(wrapper.text()).toContain('Tags (optionnel)');
    });

    test("n'envoie aucun tag pour un dépôt anonyme", async () => {
      const wrapper = mountCard();
      await submit(wrapper);

      expect(api.uploadFile.mock.calls[0][1].tags).toBeUndefined();
    });

    test('envoie les tags avec le dépôt', async () => {
      auth.state.authenticated = true;
      const wrapper = mountCard();
      await tagField(wrapper).setValue('factures');
      await tagField(wrapper).trigger('keydown', { key: 'Enter' });
      await submit(wrapper);

      expect(api.uploadFile.mock.calls[0][1].tags).toEqual(['factures']);
    });

    test('ajoute le tag tapé mais non validé au clic sur « Téléverser »', async () => {
      auth.state.authenticated = true;
      const wrapper = mountCard();
      await tagField(wrapper).setValue('photos');
      await submit(wrapper);

      expect(api.uploadFile.mock.calls[0][1].tags).toEqual(['photos']);
    });

    test('ne dépose pas quand le tag tapé est invalide', async () => {
      auth.state.authenticated = true;
      const wrapper = mountCard();
      await tagField(wrapper).setValue('a'.repeat(31));
      await submit(wrapper);

      expect(api.uploadFile).not.toHaveBeenCalled();
      expect(wrapper.text()).toContain('Un tag ne peut pas dépasser 30 caractères');
    });

    test("désactive la saisie des tags pendant l'envoi", async () => {
      auth.state.authenticated = true;
      const wrapper = mountCard();
      await submit(wrapper);

      expect(tagField(wrapper).attributes('disabled')).toBeDefined();
    });
  });
});
