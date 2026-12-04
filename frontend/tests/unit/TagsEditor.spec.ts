import { flushPromises, mount, type VueWrapper } from '@vue/test-utils';
import { beforeEach, describe, expect, test, vi } from 'vitest';

import { MyFilesError, type FileSummary } from '@/api/myFiles';
import TagsEditor from '@/components/TagsEditor.vue';

const api = vi.hoisted(() => ({ updateTags: vi.fn() }));
vi.mock('@/api/myFiles', async (importOriginal) => ({ ...(await importOriginal<object>()), ...api }));

const modal = vi.hoisted(() => ({ dismiss: vi.fn() }));
vi.mock('@ionic/vue', async (importOriginal) => ({
  ...(await importOriginal<object>()),
  modalController: { dismiss: modal.dismiss },
}));

const SONG: FileSummary = {
  token: 'Yk3f9aQ2LmZp7RtVw0YbNg',
  name: 'compo2.mp3',
  size: 1024,
  uploadedAt: '2026-12-03T10:00:00Z',
  expiresAt: '2026-12-05T10:00:00Z',
  status: 'active',
  passwordProtected: false,
  tags: ['factures', 'perso'],
};

function mountEditor(file: FileSummary = SONG): VueWrapper {
  return mount(TagsEditor, { props: { file }, attachTo: document.body });
}

const button = (wrapper: VueWrapper, text: string) => wrapper.findAll('button').find((b) => b.text() === text)!;
const chipNames = (wrapper: VueWrapper) => wrapper.findAll('.ds-tags__name').map((n) => n.text());

beforeEach(() => {
  api.updateTags.mockReset();
  modal.dismiss.mockReset();
  modal.dismiss.mockResolvedValue(true);
});

describe('TagsEditor', () => {
  test('affiche le nom du fichier et ses tags', () => {
    const wrapper = mountEditor();

    expect(wrapper.get('h2').text()).toBe('Tags de compo2.mp3');
    expect(chipNames(wrapper)).toEqual(['factures', 'perso']);
    expect(button(wrapper, 'Annuler').exists()).toBe(true);
    expect(button(wrapper, 'Enregistrer').exists()).toBe(true);
  });

  test('enregistre et ferme la fenêtre avec le fichier à jour', async () => {
    const saved = { ...SONG, tags: ['perso', 'Voyage'] };
    api.updateTags.mockResolvedValue(saved);
    const wrapper = mountEditor();

    await wrapper.get('button[aria-label="Retirer le tag factures"]').trigger('click');
    // Texte tapé sans Entrée : ajouté au moment d'enregistrer.
    await wrapper.get('input').setValue('Voyage');
    await button(wrapper, 'Enregistrer').trigger('click');
    await flushPromises();

    expect(api.updateTags).toHaveBeenCalledExactlyOnceWith(SONG.token, ['perso', 'Voyage']);
    expect(modal.dismiss).toHaveBeenCalledExactlyOnceWith(saved, 'saved');
  });

  test("n'enregistre pas quand le texte tapé est refusé", async () => {
    const wrapper = mountEditor();

    await wrapper.get('input').setValue('x'.repeat(31));
    await button(wrapper, 'Enregistrer').trigger('click');
    await flushPromises();

    expect(api.updateTags).not.toHaveBeenCalled();
    expect(wrapper.get('[role="alert"]').text()).toBe('Un tag ne peut pas dépasser 30 caractères');
  });

  test('désactive la saisie et les boutons pendant l’enregistrement', async () => {
    let answer: (file: FileSummary) => void = () => undefined;
    api.updateTags.mockImplementation(() => new Promise((resolve) => (answer = resolve)));
    const wrapper = mountEditor();

    await button(wrapper, 'Enregistrer').trigger('click');
    await flushPromises();

    expect(wrapper.get('input').attributes('disabled')).toBeDefined();
    expect(button(wrapper, 'Enregistrer').attributes('disabled')).toBeDefined();
    expect(button(wrapper, 'Annuler').attributes('disabled')).toBeDefined();

    answer(SONG);
    await flushPromises();
  });

  test('signale le début et la fin de l’enregistrement à la page', async () => {
    api.updateTags.mockRejectedValue(new MyFilesError('failed'));
    const wrapper = mountEditor();

    await button(wrapper, 'Enregistrer').trigger('click');
    await flushPromises();

    expect(wrapper.emitted('saving')).toEqual([[true], [false]]);
  });

  test('reste ouverte avec un message quand l’enregistrement échoue', async () => {
    api.updateTags.mockRejectedValue(new MyFilesError('failed'));
    const wrapper = mountEditor();

    await button(wrapper, 'Enregistrer').trigger('click');
    await flushPromises();

    expect(modal.dismiss).not.toHaveBeenCalled();
    expect(wrapper.get('[role="alert"]').text()).toBe(
      "Les tags n'ont pas pu être enregistrés. Réessayez dans quelques instants.",
    );
    expect(button(wrapper, 'Enregistrer').attributes('disabled')).toBeUndefined();
  });

  test('ferme avec « unknown » quand le fichier a disparu', async () => {
    api.updateTags.mockRejectedValue(new MyFilesError('unknown'));
    const wrapper = mountEditor();

    await button(wrapper, 'Enregistrer').trigger('click');
    await flushPromises();

    expect(modal.dismiss).toHaveBeenCalledExactlyOnceWith(undefined, 'unknown');
  });

  test('ferme avec « session-expired » quand la session a expiré', async () => {
    api.updateTags.mockRejectedValue(new MyFilesError('session-expired'));
    const wrapper = mountEditor();

    await button(wrapper, 'Enregistrer').trigger('click');
    await flushPromises();

    expect(modal.dismiss).toHaveBeenCalledExactlyOnceWith(undefined, 'session-expired');
  });

  test('« Annuler » ferme sans enregistrer', async () => {
    const wrapper = mountEditor();

    await button(wrapper, 'Annuler').trigger('click');

    expect(api.updateTags).not.toHaveBeenCalled();
    expect(modal.dismiss).toHaveBeenCalledExactlyOnceWith(undefined, 'cancel');
  });
});
