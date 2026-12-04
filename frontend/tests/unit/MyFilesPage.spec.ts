import { flushPromises, mount, type VueWrapper } from '@vue/test-utils';
import { beforeEach, describe, expect, test, vi } from 'vitest';
import { createMemoryHistory, createRouter, type Router } from 'vue-router';

import { MyFilesError, type FileSummary } from '@/api/myFiles';
import MyFilesPage from '@/views/MyFilesPage.vue';

const api = vi.hoisted(() => ({ listFiles: vi.fn(), deleteFile: vi.fn() }));
vi.mock('@/api/myFiles', async (importOriginal) => ({ ...(await importOriginal<object>()), ...api }));

const auth = vi.hoisted(() => ({ forgetSession: vi.fn(), state: { authenticated: true } }));
vi.mock('@/auth/auth', async () => {
  const { reactive } = await import('vue');
  const state = reactive(auth.state);
  auth.state = state;
  return { forgetSession: auth.forgetSession, useAuth: () => ({ state }) };
});

const overlays = vi.hoisted(() => ({ alert: vi.fn(), enter: (): void => undefined }));
vi.mock('@ionic/vue', async (importOriginal) => {
  const { onMounted: mounted } = await import('vue');
  return {
    ...(await importOriginal<object>()),
    alertController: { create: overlays.alert },
    // Hors de ion-router-outlet, l'entrée dans la page correspond au montage.
    onIonViewWillEnter: (hook: () => void) => {
      overlays.enter = hook;
      mounted(hook);
    },
  };
});

const file = (token: string, name: string, status: FileSummary['status'] = 'active'): FileSummary => ({
  token,
  name,
  size: 1024,
  uploadedAt: '2026-12-03T10:00:00Z',
  expiresAt: '2026-12-05T10:00:00Z',
  status,
  passwordProtected: false,
  tags: [],
});

const PHOTO = file('Xk3f9aQ2LmZp7RtVw0YbNg', 'IMG_9210.jpg');
const SONG = file('Yk3f9aQ2LmZp7RtVw0YbNg', 'compo2.mp3');
const MOVIE = file('Zk3f9aQ2LmZp7RtVw0YbNg', 'vacances.mp4', 'expired');

let router: Router;

async function mountPage(): Promise<VueWrapper> {
  const slot = { template: '<div><slot /></div>' };
  const wrapper = mount(MyFilesPage, {
    global: { plugins: [router], stubs: { IonPage: slot, MyFilesLayout: slot } },
  });
  await flushPromises();
  return wrapper;
}

const rowNames = (wrapper: VueWrapper) => wrapper.findAll('[data-testid="file-name"]').map((n) => n.text());
const tab = (wrapper: VueWrapper, label: string) =>
  wrapper.findAll('[data-testid="tabs"] button').find((b) => b.text() === label)!;

/** Supprime la ligne `index` en confirmant la boîte de dialogue. */
async function confirmDeletion(wrapper: VueWrapper, index: number): Promise<void> {
  overlays.alert.mockResolvedValueOnce({ present: vi.fn(), onDidDismiss: async () => ({ role: 'confirm' }) });
  await wrapper.findAll('[data-testid="delete"]')[index].trigger('click');
  await flushPromises();
}

beforeEach(async () => {
  api.listFiles.mockReset();
  api.deleteFile.mockReset();
  auth.forgetSession.mockReset();
  auth.state.authenticated = true;
  overlays.alert.mockReset();
  router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/mon-espace', name: 'MyFiles', component: { template: '<div />' } },
      { path: '/:path(.*)*', component: { template: '<div />' } },
    ],
  });
  await router.push('/mon-espace');
});

describe('MyFilesPage', () => {
  test('charge d’abord les fichiers actifs', async () => {
    api.listFiles.mockResolvedValue([PHOTO, SONG]);
    const wrapper = await mountPage();

    expect(wrapper.get('h1').text()).toBe('Mes fichiers');
    expect(api.listFiles).toHaveBeenCalledExactlyOnceWith('active');
    expect(tab(wrapper, 'Actifs').attributes('aria-pressed')).toBe('true');
    expect(tab(wrapper, 'Tous').attributes('aria-pressed')).toBe('false');
    expect(rowNames(wrapper)).toEqual(['IMG_9210.jpg', 'compo2.mp3']);
  });

  test('recharge la liste quand un autre onglet est choisi', async () => {
    api.listFiles.mockResolvedValueOnce([PHOTO]).mockResolvedValueOnce([MOVIE]);
    const wrapper = await mountPage();

    await tab(wrapper, 'Expiré').trigger('click');
    await flushPromises();

    expect(api.listFiles).toHaveBeenLastCalledWith('expired');
    expect(api.listFiles).toHaveBeenCalledTimes(2);
    expect(tab(wrapper, 'Expiré').attributes('aria-pressed')).toBe('true');
    expect(rowNames(wrapper)).toEqual(['vacances.mp4']);
  });

  test('retire la ligne après une suppression réussie', async () => {
    api.listFiles.mockResolvedValue([PHOTO, SONG]);
    api.deleteFile.mockResolvedValue(undefined);
    const wrapper = await mountPage();

    await confirmDeletion(wrapper, 0);

    expect(api.deleteFile).toHaveBeenCalledExactlyOnceWith(PHOTO.token);
    expect(rowNames(wrapper)).toEqual(['compo2.mp3']);
    expect(api.listFiles).toHaveBeenCalledOnce();
    expect(wrapper.find('[role="alert"]').exists()).toBe(false);
  });

  test("retire la ligne et prévient l'utilisateur quand le fichier avait déjà disparu", async () => {
    api.listFiles.mockResolvedValue([PHOTO, SONG]);
    api.deleteFile.mockRejectedValue(new MyFilesError('unknown'));
    const wrapper = await mountPage();

    await confirmDeletion(wrapper, 0);

    expect(rowNames(wrapper)).toEqual(['compo2.mp3']);
    expect(wrapper.get('[role="status"]').text()).toBe('Ce fichier avait déjà été supprimé.');
  });

  test('garde la ligne et affiche une erreur quand la suppression échoue', async () => {
    api.listFiles.mockResolvedValue([PHOTO, SONG]);
    api.deleteFile.mockRejectedValue(new MyFilesError('failed'));
    const wrapper = await mountPage();

    await confirmDeletion(wrapper, 0);

    expect(rowNames(wrapper)).toEqual(['IMG_9210.jpg', 'compo2.mp3']);
    expect(wrapper.get('[role="alert"]').text()).toBe(
      "Le fichier n'a pas pu être supprimé. Réessayez dans quelques instants.",
    );
  });

  test("affiche l'état vide propre à l'onglet, avec un lien pour déposer un fichier", async () => {
    api.listFiles.mockResolvedValue([]);
    const wrapper = await mountPage();

    expect(wrapper.get('[data-testid="empty"]').text()).toContain('Aucun fichier actif');
    const link = wrapper.get('[data-testid="empty"] a');
    expect(link.text()).toBe('Déposer un fichier');
    expect(link.attributes('href')).toBe('/');

    await tab(wrapper, 'Expiré').trigger('click');
    await flushPromises();
    expect(wrapper.get('[data-testid="empty"]').text()).toContain('Aucun fichier expiré');

    await tab(wrapper, 'Tous').trigger('click');
    await flushPromises();
    expect(wrapper.get('[data-testid="empty"] p').text()).toBe('Aucun fichier');
  });

  test('propose de réessayer après une erreur de chargement', async () => {
    api.listFiles.mockRejectedValueOnce(new MyFilesError('failed')).mockResolvedValueOnce([SONG]);
    const wrapper = await mountPage();

    expect(wrapper.get('[role="alert"]').text()).toBe('Impossible de charger vos fichiers.');
    await wrapper.get('[data-testid="retry"]').trigger('click');
    await flushPromises();

    expect(api.listFiles).toHaveBeenNthCalledWith(2, 'active');
    expect(rowNames(wrapper)).toEqual(['compo2.mp3']);
    expect(wrapper.find('[role="alert"]').exists()).toBe(false);
  });

  test("revient à l'accueil déconnecté quand la session a expiré", async () => {
    api.listFiles.mockRejectedValue(new MyFilesError('session-expired'));
    const replace = vi.spyOn(router, 'replace');
    await mountPage();

    expect(auth.forgetSession).toHaveBeenCalledOnce();
    expect(replace).toHaveBeenCalledWith({ path: '/', query: { session: 'expired' } });
  });

  test("revient aussi à l'accueil quand la session expire pendant une suppression", async () => {
    api.listFiles.mockResolvedValue([PHOTO]);
    api.deleteFile.mockRejectedValue(new MyFilesError('session-expired'));
    const replace = vi.spyOn(router, 'replace');
    const wrapper = await mountPage();

    await confirmDeletion(wrapper, 0);

    expect(auth.forgetSession).toHaveBeenCalledOnce();
    expect(replace).toHaveBeenCalledWith({ path: '/', query: { session: 'expired' } });
  });

  test("ignore la réponse d'un onglet quitté entre-temps", async () => {
    let answerActive: (files: FileSummary[]) => void = () => undefined;
    api.listFiles
      .mockImplementationOnce(() => new Promise((resolve) => (answerActive = resolve)))
      .mockResolvedValueOnce([MOVIE]);
    const wrapper = await mountPage();

    await tab(wrapper, 'Expiré').trigger('click');
    await flushPromises();
    answerActive([PHOTO]);
    await flushPromises();

    expect(rowNames(wrapper)).toEqual(['vacances.mp4']);
  });

  test("revient à l'accueil quand l'utilisateur est déconnecté (déconnexion native, jeton perdu)", async () => {
    api.listFiles.mockResolvedValue([PHOTO]);
    const replace = vi.spyOn(router, 'replace');
    await mountPage();

    auth.state.authenticated = false;
    await flushPromises();

    expect(replace).toHaveBeenCalledExactlyOnceWith('/');
  });

  test("ne quitte pas une autre page quand la déconnexion arrive alors qu'elle est en mémoire", async () => {
    api.listFiles.mockResolvedValue([PHOTO]);
    await mountPage();
    await router.push('/Xk3f9aQ2LmZp7RtVw0YbNg');
    const replace = vi.spyOn(router, 'replace');

    auth.state.authenticated = false;
    await flushPromises();

    expect(replace).not.toHaveBeenCalled();
  });

  test('efface le message précédent quand on revient sur la page', async () => {
    api.listFiles.mockResolvedValue([PHOTO, SONG]);
    api.deleteFile.mockRejectedValue(new MyFilesError('unknown'));
    const wrapper = await mountPage();
    await confirmDeletion(wrapper, 0);
    expect(wrapper.find('[role="status"]').exists()).toBe(true);

    overlays.enter();
    await flushPromises();

    expect(wrapper.find('[role="status"]').exists()).toBe(false);
  });

  test("une session expirée ne mène qu'à l'accueil avec le message d'expiration", async () => {
    api.listFiles.mockRejectedValue(new MyFilesError('session-expired'));
    auth.forgetSession.mockImplementation(async () => {
      auth.state.authenticated = false;
    });
    const replace = vi.spyOn(router, 'replace');
    await mountPage();

    expect(replace).toHaveBeenCalledExactlyOnceWith({ path: '/', query: { session: 'expired' } });
  });
});
