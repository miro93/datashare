import { flushPromises, mount, type VueWrapper } from '@vue/test-utils';
import { afterEach, beforeEach, describe, expect, test, vi } from 'vitest';
import { createMemoryHistory, createRouter, type Router } from 'vue-router';

import type { FileSummary } from '@/api/myFiles';
import MyFileRow from '@/components/MyFileRow.vue';

const overlays = vi.hoisted(() => ({ alert: vi.fn(), actionSheet: vi.fn() }));
vi.mock('@ionic/vue', async (importOriginal) => ({
  ...(await importOriginal<object>()),
  alertController: { create: overlays.alert },
  actionSheetController: { create: overlays.actionSheet },
}));

/** Fenêtre Ionic simulée, fermée avec le rôle choisi par le test. */
function closedWith(role: string) {
  return { present: vi.fn(async () => undefined), onDidDismiss: vi.fn(async () => ({ role })) };
}

const ACTIVE: FileSummary = {
  token: 'Xk3f9aQ2LmZp7RtVw0YbNg',
  name: 'compo2.mp3',
  size: 2_516_582,
  uploadedAt: '2026-12-03T10:00:00Z',
  expiresAt: '2026-12-05T10:00:00Z',
  status: 'active',
  passwordProtected: false,
  tags: [],
  downloadUrl: 'https://datashare.test/Xk3f9aQ2LmZp7RtVw0YbNg',
};

const EXPIRED: FileSummary = {
  ...ACTIVE,
  token: 'Ab3f9aQ2LmZp7RtVw0YbNg',
  name: 'vacances_ardeche.mp4',
  size: 1_181_116_006,
  uploadedAt: '2026-11-20T10:00:00Z',
  expiresAt: '2026-11-27T10:00:00Z',
  status: 'expired',
  downloadUrl: undefined,
};

let router: Router;

function mountRow(file: FileSummary): VueWrapper {
  return mount(MyFileRow, { props: { file }, global: { plugins: [router] } });
}

const deleteButton = (wrapper: VueWrapper) => wrapper.get('[data-testid="delete"]');
const openLink = (wrapper: VueWrapper) => wrapper.find('a[data-testid="open"]');

beforeEach(async () => {
  vi.useFakeTimers({ toFake: ['Date'] });
  vi.setSystemTime(new Date('2026-12-04T12:00:00Z'));
  overlays.alert.mockReset();
  overlays.actionSheet.mockReset();
  router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/:path(.*)*', component: { template: '<div />' } }],
  });
  await router.push('/mon-espace');
});

afterEach(() => {
  vi.useRealTimers();
});

describe('MyFileRow', () => {
  test('affiche la taille, la date d’envoi et l’échéance sur la seconde ligne', () => {
    const wrapper = mountRow(ACTIVE);

    expect(wrapper.get('[data-testid="file-name"]').text()).toBe('compo2.mp3');
    expect(wrapper.get('[data-testid="file-name"]').attributes('title')).toBe('compo2.mp3');
    expect(wrapper.get('[data-testid="file-meta"]').text()).toBe('2,4 Mo · envoyé le 3 déc. · expire demain');
  });

  test('affiche un cadenas seulement pour les fichiers protégés par mot de passe', () => {
    expect(mountRow(ACTIVE).find('[data-testid="lock"]').exists()).toBe(false);

    const lock = mountRow({ ...ACTIVE, passwordProtected: true }).get('[data-testid="lock"]');
    expect(lock.attributes('aria-label')).toBe('Protégé par mot de passe');
  });

  test('un fichier actif propose « Supprimer » et « Accéder », qui mène à sa page de téléchargement', () => {
    const wrapper = mountRow(ACTIVE);

    expect(deleteButton(wrapper).text()).toBe('Supprimer');
    expect(openLink(wrapper).text()).toBe('Accéder');
    expect(openLink(wrapper).attributes('href')).toBe('/Xk3f9aQ2LmZp7RtVw0YbNg');
    expect(wrapper.text()).not.toContain('Ce fichier a expiré');
  });

  test('un fichier expiré affiche la phrase d’expiration et seulement « Supprimer »', () => {
    const wrapper = mountRow(EXPIRED);

    expect(wrapper.get('[data-testid="file-meta"]').text()).toBe('1,1 Go · envoyé le 20 nov. · Expiré');
    expect(wrapper.text()).toContain("Ce fichier a expiré, il n'est plus stocké chez nous");
    expect(deleteButton(wrapper).text()).toBe('Supprimer');
    expect(openLink(wrapper).exists()).toBe(false);
  });

  test('émet « delete » seulement après confirmation', async () => {
    const wrapper = mountRow(ACTIVE);

    overlays.alert.mockResolvedValueOnce(closedWith('cancel'));
    await deleteButton(wrapper).trigger('click');
    await flushPromises();
    expect(overlays.alert).toHaveBeenCalledWith(
      expect.objectContaining({
        message: 'Supprimer compo2.mp3 ? Cette action est définitive.',
        buttons: [
          expect.objectContaining({ text: 'Annuler', role: 'cancel' }),
          expect.objectContaining({ text: 'Supprimer', role: 'confirm' }),
        ],
      }),
    );
    expect(wrapper.emitted('delete')).toBeUndefined();

    overlays.alert.mockResolvedValueOnce(closedWith('confirm'));
    await deleteButton(wrapper).trigger('click');
    await flushPromises();
    expect(wrapper.emitted('delete')).toHaveLength(1);
  });

  describe('tags', () => {
    const chips = (wrapper: VueWrapper) => wrapper.findAll('[data-testid="tags"] button');

    test('affiche les tags en pastilles sous la seconde ligne', () => {
      const wrapper = mountRow({ ...ACTIVE, tags: ['factures', 'perso'] });

      expect(chips(wrapper).map((c) => c.text())).toEqual(['factures', 'perso']);
      expect(chips(wrapper)[0].attributes('aria-label')).toBe('Filtrer sur le tag factures');
      // Les pastilles suivent la seconde ligne, dans le même bloc de texte.
      expect(wrapper.find('.ds-row__text [data-testid="file-meta"] + [data-testid="tags"]').exists()).toBe(true);
    });

    test('sans tag, aucune liste de pastilles', () => {
      expect(mountRow(ACTIVE).find('[data-testid="tags"]').exists()).toBe(false);
    });

    test('émet « select-tag » au clic sur une pastille', async () => {
      const wrapper = mountRow({ ...ACTIVE, tags: ['factures', 'perso'] });

      await chips(wrapper)[1].trigger('click');

      expect(wrapper.emitted('select-tag')).toEqual([['perso']]);
    });

    test('émet « edit-tags » depuis le bouton « Tags », aussi pour un fichier expiré', async () => {
      for (const file of [ACTIVE, EXPIRED]) {
        const wrapper = mountRow(file);
        const button = wrapper.get('[data-testid="edit-tags"]');

        expect(button.text()).toBe('Tags');
        expect(button.attributes('aria-label')).toBe(`Tags de ${file.name}`);
        await button.trigger('click');
        expect(wrapper.emitted('edit-tags')).toHaveLength(1);
      }
    });
  });

  describe('menu « ⋮ » (mobile)', () => {
    const moreButton = (wrapper: VueWrapper) => wrapper.get('button[aria-label="Actions pour compo2.mp3"]');

    test('propose Accéder, Modifier les tags, Supprimer et Annuler pour un fichier actif', async () => {
      overlays.actionSheet.mockResolvedValueOnce(closedWith('cancel'));
      const wrapper = mountRow(ACTIVE);

      await moreButton(wrapper).trigger('click');
      await flushPromises();

      const { buttons } = overlays.actionSheet.mock.calls[0][0] as { buttons: { text: string }[] };
      expect(buttons.map((b) => b.text)).toEqual(['Accéder', 'Modifier les tags', 'Supprimer', 'Annuler']);
      expect(overlays.alert).not.toHaveBeenCalled();
      expect(wrapper.emitted('delete')).toBeUndefined();
    });

    test('sans « Accéder » pour un fichier expiré', async () => {
      overlays.actionSheet.mockResolvedValueOnce(closedWith('cancel'));
      const wrapper = mountRow(EXPIRED);

      await wrapper.get('button[aria-label="Actions pour vacances_ardeche.mp4"]').trigger('click');
      await flushPromises();

      const { buttons } = overlays.actionSheet.mock.calls[0][0] as { buttons: { text: string }[] };
      expect(buttons.map((b) => b.text)).toEqual(['Modifier les tags', 'Supprimer', 'Annuler']);
    });

    test('« Accéder » ouvre la page de téléchargement', async () => {
      overlays.actionSheet.mockResolvedValueOnce(closedWith('open'));
      const wrapper = mountRow(ACTIVE);

      await moreButton(wrapper).trigger('click');
      await flushPromises();

      expect(router.currentRoute.value.path).toBe('/Xk3f9aQ2LmZp7RtVw0YbNg');
    });

    test('« Modifier les tags » émet « edit-tags »', async () => {
      overlays.actionSheet.mockResolvedValueOnce(closedWith('edit-tags'));
      const wrapper = mountRow(ACTIVE);

      await moreButton(wrapper).trigger('click');
      await flushPromises();

      expect(wrapper.emitted('edit-tags')).toHaveLength(1);
      expect(wrapper.emitted('delete')).toBeUndefined();
    });

    test('« Supprimer » demande confirmation avant d’émettre « delete »', async () => {
      overlays.actionSheet.mockResolvedValueOnce(closedWith('destructive'));
      overlays.alert.mockResolvedValueOnce(closedWith('confirm'));
      const wrapper = mountRow(ACTIVE);

      await moreButton(wrapper).trigger('click');
      await flushPromises();

      expect(overlays.alert).toHaveBeenCalledOnce();
      expect(wrapper.emitted('delete')).toHaveLength(1);
    });
  });
});
