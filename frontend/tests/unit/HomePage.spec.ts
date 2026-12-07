import { mount, type VueWrapper } from '@vue/test-utils';
import { afterEach, describe, expect, test, vi } from 'vitest';
import { defineComponent, nextTick, reactive } from 'vue';

import { requestHomeReset } from '@/navigation/homeReset';
import HomePage from '@/views/HomePage.vue';

vi.mock('@/auth/auth', () => ({
  useAuth: () => ({
    state: reactive({ ready: true, authenticated: false, profile: null }),
    login: vi.fn(),
    logout: vi.fn(),
  }),
}));

const route = vi.hoisted(() => ({ query: {} as Record<string, string> }));
vi.mock('vue-router', () => ({ useRouter: () => ({ push: vi.fn() }), useRoute: () => route }));

/** La carte elle-même a ses propres tests : ici, on vérifie seulement quel fichier elle reçoit. */
const UploadCardStub = defineComponent({
  name: 'UploadCard',
  props: { file: { type: File, required: true } },
  emits: ['change'],
  template: '<button type="button" data-testid="change-file" @click="$emit(\'change\')">{{ file.name }}</button>',
});

function mountPage(): VueWrapper {
  const slot = { template: '<div><slot /></div>' };
  return mount(HomePage, {
    attachTo: document.body,
    global: { stubs: { IonPage: slot, IonContent: slot, UploadCard: UploadCardStub } },
  });
}

/** Simule le choix (ou l'annulation, avec une liste vide) dans le sélecteur de fichiers. */
async function choose(wrapper: VueWrapper, files: File[]): Promise<void> {
  const input = wrapper.get('input[type="file"]');
  Object.defineProperty(input.element, 'files', { value: files, configurable: true });
  await input.trigger('change');
}

const report = new File(['Bonjour'], 'compte-rendu.txt', { type: 'text/plain' });

afterEach(() => {
  route.query = {};
  vi.restoreAllMocks();
  document.body.replaceChildren();
});

describe('HomePage', () => {
  test('ouvre le sélecteur au clic sur le nuage', async () => {
    const click = vi.spyOn(HTMLInputElement.prototype, 'click').mockImplementation(() => undefined);
    const wrapper = mountPage();

    const button = wrapper.get('button[aria-label="Ajouter un fichier"]');
    expect(button.attributes('disabled')).toBeUndefined();
    await button.trigger('click');

    expect(click).toHaveBeenCalledTimes(1);
  });

  test('affiche la carte quand un fichier est choisi', async () => {
    const wrapper = mountPage();

    await choose(wrapper, [report]);

    expect(wrapper.text()).not.toContain('Tu veux partager un fichier ?');
    expect(wrapper.getComponent(UploadCardStub).props('file')).toBe(report);
  });

  test('sur mobile, le pied de page est masqué sous la carte, comme sur la maquette iPhone', async () => {
    // Issue #18 : la classe ne masque le pied de page qu'en dessous de 768 px (CSS de la page).
    const wrapper = mountPage();
    expect(wrapper.get('footer').classes()).not.toContain('ds-footer--under-card');

    await choose(wrapper, [report]);

    expect(wrapper.get('footer').classes()).toContain('ds-footer--under-card');
  });

  test('« Changer » rouvre le sélecteur ; une sélection annulée garde le fichier précédent', async () => {
    const click = vi.spyOn(HTMLInputElement.prototype, 'click').mockImplementation(() => undefined);
    const wrapper = mountPage();
    await choose(wrapper, [report]);

    await wrapper.get('[data-testid="change-file"]').trigger('click');
    expect(click).toHaveBeenCalledTimes(1);
    await choose(wrapper, []);

    expect(wrapper.getComponent(UploadCardStub).props('file')).toBe(report);
  });

  test('un nouveau choix remplace le fichier', async () => {
    const wrapper = mountPage();
    const other = new File(['x'], 'autre.txt');

    await choose(wrapper, [report]);
    await choose(wrapper, [other]);

    expect(wrapper.getComponent(UploadCardStub).props('file')).toBe(other);
  });

  test("le logo ramène à l'accueil vide", async () => {
    const wrapper = mountPage();
    await choose(wrapper, [report]);

    requestHomeReset();
    await nextTick();

    expect(wrapper.text()).toContain('Tu veux partager un fichier ?');
    expect(wrapper.findComponent(UploadCardStub).exists()).toBe(false);
  });

  test("prévient que la session a expiré quand l'adresse porte ?session=expired", () => {
    expect(mountPage().text()).not.toContain('Votre session a expiré');

    route.query = { session: 'expired' };
    const callout = mountPage().get('[role="status"]');

    expect(callout.text()).toBe('Votre session a expiré. Reconnectez-vous.');
  });
});
