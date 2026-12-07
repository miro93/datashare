import { flushPromises, mount, type VueWrapper } from '@vue/test-utils';
import { beforeEach, describe, expect, test, vi } from 'vitest';
import { createMemoryHistory, createRouter, type Router } from 'vue-router';

import { MyFilesError, type FileSummary } from '@/api/myFiles';
import TagsEditor from '@/components/TagsEditor.vue';
import MyFilesPage from '@/views/MyFilesPage.vue';

const api = vi.hoisted(() => ({ listFiles: vi.fn(), listTags: vi.fn(), deleteFile: vi.fn() }));
vi.mock('@/api/myFiles', async (importOriginal) => ({ ...(await importOriginal<object>()), ...api }));

const auth = vi.hoisted(() => ({ forgetSession: vi.fn(), state: { authenticated: true } }));
vi.mock('@/auth/auth', async () => {
  const { reactive } = await import('vue');
  const state = reactive(auth.state);
  auth.state = state;
  return { forgetSession: auth.forgetSession, useAuth: () => ({ state }) };
});

const overlays = vi.hoisted(() => ({ alert: vi.fn(), modal: vi.fn(), enter: (): void => undefined }));
vi.mock('@ionic/vue', async (importOriginal) => {
  const { onMounted: mounted } = await import('vue');
  return {
    ...(await importOriginal<object>()),
    alertController: { create: overlays.alert },
    modalController: { create: overlays.modal },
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

/** Ouvre la fenêtre des tags de la ligne `index`, fermée par l'éditeur avec `data` et `role`. */
async function editTags(wrapper: VueWrapper, index: number, role: string, data?: FileSummary): Promise<void> {
  overlays.modal.mockResolvedValueOnce({ present: vi.fn(), onDidDismiss: async () => ({ data, role }) });
  await wrapper.findAll('[data-testid="edit-tags"]')[index].trigger('click');
  await flushPromises();
}

const tagFilter = (wrapper: VueWrapper) => wrapper.get<HTMLSelectElement>('select');
const tagOptions = (wrapper: VueWrapper) =>
  tagFilter(wrapper)
    .findAll('option')
    .map((o) => o.text());

beforeEach(async () => {
  api.listFiles.mockReset();
  api.listTags.mockReset();
  api.listTags.mockResolvedValue([]);
  overlays.modal.mockReset();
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
  describe('tags', () => {
    const PHOTO_FACTURES = { ...PHOTO, tags: ['factures', 'perso'] };

    test('charge la liste des tags à côté des onglets', async () => {
      api.listFiles.mockResolvedValue([PHOTO]);
      api.listTags.mockResolvedValue(['factures', 'perso']);
      const wrapper = await mountPage();

      const select = tagFilter(wrapper);
      const label = wrapper.get(`label[for="${select.attributes('id')}"]`);
      expect(label.text()).toBe('Filtrer par tag');
      expect(tagOptions(wrapper)).toEqual(['Tous les tags', 'factures', 'perso']);
      expect(select.element.value).toBe('');
      expect(api.listTags).toHaveBeenCalledOnce();
    });

    test("recharge avec le tag choisi, combiné à l'onglet", async () => {
      api.listFiles.mockResolvedValue([PHOTO]);
      api.listTags.mockResolvedValue(['factures', 'perso']);
      const wrapper = await mountPage();

      await tagFilter(wrapper).setValue('factures');
      await flushPromises();
      expect(api.listFiles).toHaveBeenLastCalledWith('active', 'factures');

      await tab(wrapper, 'Tous').trigger('click');
      await flushPromises();
      expect(api.listFiles).toHaveBeenLastCalledWith('all', 'factures');

      await tagFilter(wrapper).setValue('');
      await flushPromises();
      expect(api.listFiles).toHaveBeenLastCalledWith('all');
    });

    test("ignore la réponse d'un tag quitté entre-temps", async () => {
      let answerFactures: (files: FileSummary[]) => void = () => undefined;
      api.listTags.mockResolvedValue(['factures', 'perso']);
      api.listFiles
        .mockResolvedValueOnce([PHOTO, SONG])
        .mockImplementationOnce(() => new Promise((resolve) => (answerFactures = resolve)))
        .mockResolvedValueOnce([SONG]);
      const wrapper = await mountPage();

      await tagFilter(wrapper).setValue('factures');
      await tagFilter(wrapper).setValue('perso');
      await flushPromises();
      answerFactures([PHOTO]);
      await flushPromises();

      expect(rowNames(wrapper)).toEqual(['compo2.mp3']);
    });

    test("sélectionne le tag d'une pastille cliquée", async () => {
      api.listFiles.mockResolvedValue([PHOTO_FACTURES]);
      api.listTags.mockResolvedValue(['factures', 'perso']);
      const wrapper = await mountPage();

      await wrapper.get('button[aria-label="Filtrer sur le tag perso"]').trigger('click');
      await flushPromises();

      expect(tagFilter(wrapper).element.value).toBe('perso');
      expect(api.listFiles).toHaveBeenLastCalledWith('active', 'perso');
    });

    test('affiche le texte vide avec le tag', async () => {
      api.listFiles.mockResolvedValueOnce([PHOTO]).mockResolvedValue([]);
      api.listTags.mockResolvedValue(['factures']);
      const wrapper = await mountPage();

      await tagFilter(wrapper).setValue('factures');
      await flushPromises();
      expect(wrapper.get('[data-testid="empty"] p').text()).toBe('Aucun fichier actif avec le tag « factures »');

      await tab(wrapper, 'Tous').trigger('click');
      await flushPromises();
      expect(wrapper.get('[data-testid="empty"] p').text()).toBe('Aucun fichier avec le tag « factures »');

      await tab(wrapper, 'Expiré').trigger('click');
      await flushPromises();
      expect(wrapper.get('[data-testid="empty"] p').text()).toBe('Aucun fichier expiré avec le tag « factures »');
    });

    test('ouvre la fenêtre des tags du fichier', async () => {
      api.listFiles.mockResolvedValue([PHOTO, SONG]);
      const wrapper = await mountPage();

      await editTags(wrapper, 1, 'cancel');

      expect(overlays.modal).toHaveBeenCalledExactlyOnceWith(
        expect.objectContaining({
          component: TagsEditor,
          componentProps: expect.objectContaining({ file: SONG }),
          // Issue #32 : taille ajustée au contenu sur ordinateur (theme/variables.css).
          cssClass: 'ds-tags-modal',
        }),
      );
      expect(rowNames(wrapper)).toEqual(['IMG_9210.jpg', 'compo2.mp3']);
      expect(api.listTags).toHaveBeenCalledOnce();
    });

    test('met à jour la ligne et la liste des tags après enregistrement', async () => {
      api.listFiles.mockResolvedValue([PHOTO, SONG]);
      api.listTags.mockResolvedValueOnce([]).mockResolvedValueOnce(['voyage']);
      const wrapper = await mountPage();

      await editTags(wrapper, 0, 'saved', { ...PHOTO, tags: ['voyage'] });

      expect(wrapper.findAll('[data-testid="tags"] button').map((c) => c.text())).toEqual(['voyage']);
      expect(tagOptions(wrapper)).toEqual(['Tous les tags', 'voyage']);
      expect(api.listFiles).toHaveBeenCalledOnce();
    });

    test('revient à « Tous les tags » quand le tag filtré disparaît', async () => {
      api.listFiles.mockResolvedValueOnce([PHOTO]).mockResolvedValueOnce([PHOTO_FACTURES]);
      api.listFiles.mockResolvedValueOnce([PHOTO, SONG]);
      api.listTags.mockResolvedValueOnce(['factures', 'perso']).mockResolvedValueOnce(['perso']);
      const wrapper = await mountPage();
      await tagFilter(wrapper).setValue('factures');
      await flushPromises();

      await editTags(wrapper, 0, 'saved', { ...PHOTO, tags: ['perso'] });

      expect(tagFilter(wrapper).element.value).toBe('');
      expect(tagOptions(wrapper)).toEqual(['Tous les tags', 'perso']);
      expect(api.listFiles).toHaveBeenLastCalledWith('active');
      expect(rowNames(wrapper)).toEqual(['IMG_9210.jpg', 'compo2.mp3']);
    });

    test('retire la ligne qui ne porte plus le tag filtré, toujours présent ailleurs', async () => {
      const SONG_FACTURES = { ...SONG, tags: ['factures'] };
      api.listFiles.mockResolvedValueOnce([]).mockResolvedValueOnce([PHOTO_FACTURES, SONG_FACTURES]);
      api.listTags.mockResolvedValue(['factures', 'perso']);
      const wrapper = await mountPage();
      await tagFilter(wrapper).setValue('factures');
      await flushPromises();

      await editTags(wrapper, 0, 'saved', { ...PHOTO, tags: ['perso'] });

      expect(rowNames(wrapper)).toEqual(['compo2.mp3']);
      expect(tagFilter(wrapper).element.value).toBe('factures');
      expect(api.listFiles).toHaveBeenCalledTimes(2);
    });

    test('retire la ligne avec « Ce fichier avait déjà été supprimé. » quand la fenêtre le signale', async () => {
      api.listFiles.mockResolvedValue([PHOTO, SONG]);
      const wrapper = await mountPage();

      await editTags(wrapper, 0, 'unknown');

      expect(rowNames(wrapper)).toEqual(['compo2.mp3']);
      expect(wrapper.get('[role="status"]').text()).toBe('Ce fichier avait déjà été supprimé.');
    });

    test('revient à « Tous les tags » quand le seul fichier du tag filtré est supprimé', async () => {
      api.listFiles.mockResolvedValueOnce([PHOTO_FACTURES, SONG]).mockResolvedValueOnce([PHOTO_FACTURES]);
      api.listFiles.mockResolvedValueOnce([SONG]);
      api.listTags.mockResolvedValueOnce(['factures', 'perso']).mockResolvedValueOnce(['perso']);
      api.deleteFile.mockResolvedValue(undefined);
      const wrapper = await mountPage();
      await tagFilter(wrapper).setValue('factures');
      await flushPromises();

      await confirmDeletion(wrapper, 0);

      expect(tagFilter(wrapper).element.value).toBe('');
      expect(tagOptions(wrapper)).toEqual(['Tous les tags', 'perso']);
      expect(api.listFiles).toHaveBeenLastCalledWith('active');
      expect(rowNames(wrapper)).toEqual(['compo2.mp3']);
    });

    test('met à jour la liste des tags quand le fichier avait déjà été supprimé', async () => {
      api.listFiles.mockResolvedValueOnce([PHOTO_FACTURES, SONG]).mockResolvedValueOnce([PHOTO_FACTURES]);
      api.listFiles.mockResolvedValueOnce([SONG]);
      api.listTags.mockResolvedValueOnce(['factures', 'perso']).mockResolvedValueOnce(['perso']);
      api.deleteFile.mockRejectedValue(new MyFilesError('unknown'));
      const wrapper = await mountPage();
      await tagFilter(wrapper).setValue('factures');
      await flushPromises();

      await confirmDeletion(wrapper, 0);

      expect(tagFilter(wrapper).element.value).toBe('');
      expect(tagOptions(wrapper)).toEqual(['Tous les tags', 'perso']);
      expect(wrapper.get('[role="status"]').text()).toBe('Ce fichier avait déjà été supprimé.');
    });

    test('met à jour la liste des tags quand la fenêtre signale un fichier disparu', async () => {
      api.listFiles.mockResolvedValueOnce([PHOTO_FACTURES, SONG]).mockResolvedValueOnce([PHOTO_FACTURES]);
      api.listFiles.mockResolvedValueOnce([SONG]);
      api.listTags.mockResolvedValueOnce(['factures', 'perso']).mockResolvedValueOnce(['perso']);
      const wrapper = await mountPage();
      await tagFilter(wrapper).setValue('factures');
      await flushPromises();

      await editTags(wrapper, 0, 'unknown');

      expect(tagFilter(wrapper).element.value).toBe('');
      expect(tagOptions(wrapper)).toEqual(['Tous les tags', 'perso']);
      expect(wrapper.get('[role="status"]').text()).toBe('Ce fichier avait déjà été supprimé.');
    });

    test('la fenêtre ne se ferme pas (fond, Échap, geste) pendant l’enregistrement', async () => {
      api.listFiles.mockResolvedValue([PHOTO]);
      const wrapper = await mountPage();
      await editTags(wrapper, 0, 'cancel');
      const options = overlays.modal.mock.calls[0][0];
      const canDismiss = (role: string) => options.canDismiss(undefined, role);

      expect(await canDismiss('backdrop')).toBe(true);
      options.componentProps.onSaving(true);
      expect(await canDismiss('backdrop')).toBe(false);
      expect(await canDismiss('gesture')).toBe(false);
      expect(await canDismiss('cancel')).toBe(false);
      // Le résultat de l'envoi, lui, ferme la fenêtre.
      expect(await canDismiss('saved')).toBe(true);
      expect(await canDismiss('unknown')).toBe(true);
      expect(await canDismiss('session-expired')).toBe(true);
      options.componentProps.onSaving(false);
      expect(await canDismiss('gesture')).toBe(true);
    });

    test('ajoute au filtre le tag d’une pastille absent de la liste', async () => {
      api.listFiles.mockResolvedValue([PHOTO_FACTURES]);
      api.listTags.mockResolvedValueOnce(['perso']).mockResolvedValueOnce(['factures', 'perso']);
      const wrapper = await mountPage();

      await wrapper.get('button[aria-label="Filtrer sur le tag factures"]').trigger('click');
      await flushPromises();

      expect(tagFilter(wrapper).element.value).toBe('factures');
      expect(tagOptions(wrapper)).toEqual(['Tous les tags', 'factures', 'perso']);
      expect(api.listFiles).toHaveBeenLastCalledWith('active', 'factures');
    });

    test('quitte la page pour une session expirée signalée par la fenêtre', async () => {
      api.listFiles.mockResolvedValue([PHOTO]);
      const replace = vi.spyOn(router, 'replace');
      const wrapper = await mountPage();

      await editTags(wrapper, 0, 'session-expired');

      expect(auth.forgetSession).toHaveBeenCalledOnce();
      expect(replace).toHaveBeenCalledWith({ path: '/', query: { session: 'expired' } });
    });
  });
});
