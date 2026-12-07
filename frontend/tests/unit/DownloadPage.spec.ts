import { flushPromises, mount, type VueWrapper } from '@vue/test-utils';
import { beforeEach, describe, expect, test, vi } from 'vitest';
import { reactive } from 'vue';

import { DownloadError, type DownloadInfo } from '@/api/downloads';
import DownloadPage from '@/views/DownloadPage.vue';

const TOKEN = 'Xk3f9aQ2LmZp7RtVw0YbNg';

const api = vi.hoisted(() => ({
  fetchDownloadInfo: vi.fn(),
  requestDownloadUrl: vi.fn(),
  startDownload: vi.fn(),
}));

vi.mock('@/api/downloads', async (importOriginal) => ({ ...(await importOriginal<object>()), ...api }));
vi.mock('vue-router', () => ({ useRoute: () => ({ params: { token: TOKEN } }), useRouter: () => ({ push: vi.fn() }) }));
vi.mock('@/auth/auth', () => ({
  useAuth: () => ({
    state: reactive({ ready: true, authenticated: false, profile: null }),
    login: vi.fn(),
    logout: vi.fn(),
  }),
}));

const inDays = (days: number) => new Date(Date.now() + days * 86_400_000).toISOString();

function file(overrides: Partial<DownloadInfo> = {}): DownloadInfo {
  return {
    name: 'IMG_9210.jpg',
    mimeType: 'image/jpeg',
    size: 2_726_298,
    expiresAt: inDays(3),
    passwordProtected: false,
    ...overrides,
  };
}

async function open(info: DownloadInfo | DownloadError): Promise<VueWrapper> {
  if (info instanceof DownloadError) api.fetchDownloadInfo.mockRejectedValue(info);
  else api.fetchDownloadInfo.mockResolvedValue(info);
  const slot = { template: '<div><slot /></div>' };
  const wrapper = mount(DownloadPage, { global: { stubs: { IonPage: slot, IonContent: slot } } });
  await flushPromises();
  return wrapper;
}

const button = (wrapper: VueWrapper) => wrapper.get('button[type="submit"]');

describe('DownloadPage', () => {
  beforeEach(() => {
    Object.values(api).forEach((mock) => mock.mockReset());
    api.requestDownloadUrl.mockResolvedValue('https://datashare.test/contenu?ticket=t');
  });

  test("demande aux moteurs de recherche de ne pas indexer la page, le temps qu'elle est affichée", async () => {
    // Issue #43 : un lien de téléchargement est privé.
    const robots = () => document.head.querySelector('meta[name="robots"]')?.getAttribute('content');
    const wrapper = await open(file());

    expect(robots()).toBe('noindex, nofollow');

    wrapper.unmount();
    expect(robots()).toBeUndefined();
  });

  test('les métadonnées du fichier sont affichées avant le téléchargement', async () => {
    const wrapper = await open(file());

    expect(api.fetchDownloadInfo).toHaveBeenCalledWith(TOKEN);
    expect(wrapper.get('h1').text()).toBe('Télécharger un fichier');
    expect(wrapper.get('[data-testid="file-name"]').text()).toBe('IMG_9210.jpg');
    expect(wrapper.get('[data-testid="file-size"]').text()).toBe('2,6 Mo');
    expect(wrapper.text()).toContain('Ce fichier expirera dans 3 jours.');
  });

  test('un fichier sans mot de passe se télécharge en un clic', async () => {
    const wrapper = await open(file());

    expect(wrapper.find('input').exists()).toBe(false);
    expect(button(wrapper).attributes('disabled')).toBeUndefined();
    await wrapper.get('form').trigger('submit');
    await flushPromises();

    expect(api.requestDownloadUrl).toHaveBeenCalledWith(TOKEN, undefined);
    expect(api.startDownload).toHaveBeenCalledWith('https://datashare.test/contenu?ticket=t');
  });

  test('un fichier protégé demande le mot de passe, et le bouton attend sa saisie', async () => {
    const wrapper = await open(file({ passwordProtected: true }));

    expect(wrapper.get('label').text()).toBe('Mot de passe');
    expect(button(wrapper).attributes('disabled')).toBeDefined();

    await wrapper.get('input').setValue('secret123');
    expect(button(wrapper).attributes('disabled')).toBeUndefined();
    await wrapper.get('form').trigger('submit');
    await flushPromises();

    expect(api.requestDownloadUrl).toHaveBeenCalledWith(TOKEN, 'secret123');
    expect(api.startDownload).toHaveBeenCalledOnce();
  });

  test("un mot de passe trop court est refusé sans appeler l'API", async () => {
    const wrapper = await open(file({ passwordProtected: true }));

    await wrapper.get('input').setValue('court');
    await wrapper.get('form').trigger('submit');

    expect(api.requestDownloadUrl).not.toHaveBeenCalled();
    expect(wrapper.get('[role="alert"]').text()).toContain('au moins 6 caractères');
    expect(wrapper.get('input').attributes('aria-invalid')).toBe('true');
  });

  test('un mot de passe incorrect est signalé sous le champ', async () => {
    api.requestDownloadUrl.mockRejectedValue(new DownloadError('wrong-password'));
    const wrapper = await open(file({ passwordProtected: true }));

    await wrapper.get('input').setValue('mauvais1');
    await wrapper.get('form').trigger('submit');
    await flushPromises();

    expect(wrapper.get('[role="alert"]').text()).toBe('Mot de passe incorrect.');
    expect(api.startDownload).not.toHaveBeenCalled();
  });

  test("trop d'essais : le délai d'attente est annoncé", async () => {
    api.requestDownloadUrl.mockRejectedValue(new DownloadError('too-many-attempts', 540));
    const wrapper = await open(file({ passwordProtected: true }));

    await wrapper.get('input').setValue('mauvais1');
    await wrapper.get('form').trigger('submit');
    await flushPromises();

    expect(wrapper.get('[role="alert"]').text()).toBe('Trop de mots de passe incorrects. Réessayez dans 9 minutes.');
  });

  test('un lien expiré affiche une erreur explicite, sans formulaire', async () => {
    const wrapper = await open(new DownloadError('expired'));

    expect(wrapper.get('[role="alert"]').text()).toBe(
      "Ce fichier n'est plus disponible en téléchargement car il a expiré.",
    );
    expect(wrapper.find('form').exists()).toBe(false);
  });

  test('un lien inconnu affiche une erreur explicite', async () => {
    const wrapper = await open(new DownloadError('unknown'));

    expect(wrapper.get('[role="alert"]').text()).toBe("Ce lien de téléchargement n'existe pas.");
  });

  test('un lien qui expire pendant la visite bascule sur le message d’expiration', async () => {
    api.requestDownloadUrl.mockRejectedValue(new DownloadError('expired'));
    const wrapper = await open(file());

    await wrapper.get('form').trigger('submit');
    await flushPromises();

    expect(wrapper.find('form').exists()).toBe(false);
    expect(wrapper.text()).toContain('il a expiré');
  });

  test("une panne de l'API est signalée", async () => {
    const wrapper = await open(new DownloadError('failed'));

    expect(wrapper.get('[role="alert"]').text()).toContain("n'a pas pu être chargé");
  });

  test('une expiration proche est mise en avant', async () => {
    const wrapper = await open(file({ expiresAt: inDays(1) }));

    expect(wrapper.find('.ds-callout--warning').text()).toBe('Ce fichier expirera demain.');
  });
});
