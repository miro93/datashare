import { mount } from '@vue/test-utils';
import { beforeEach, describe, expect, test, vi } from 'vitest';
import { reactive } from 'vue';

import AppHeader from '@/components/AppHeader.vue';
import { homeResets } from '@/navigation/homeReset';

const state = reactive({ ready: true, authenticated: false, profile: null as { email: string } | null });
const login = vi.fn();
const logout = vi.fn();

vi.mock('@/auth/auth', () => ({ useAuth: () => ({ state, login, logout }) }));
const push = vi.fn();
vi.mock('vue-router', () => ({ useRouter: () => ({ push }) }));

describe('AppHeader', () => {
  beforeEach(() => {
    state.ready = true;
    state.authenticated = false;
    state.profile = null;
    login.mockClear();
    logout.mockClear();
  });

  test('un visiteur anonyme voit « Se connecter », qui lance la connexion', async () => {
    const wrapper = mount(AppHeader);
    const button = wrapper.get('button');
    expect(button.text()).toBe('Se connecter');
    await button.trigger('click');
    expect(login).toHaveBeenCalledExactlyOnceWith();
  });

  test('un utilisateur connecté voit son email, « Mon espace » et « Déconnexion »', async () => {
    state.authenticated = true;
    state.profile = { email: 'claire@example.org' };
    const wrapper = mount(AppHeader);
    expect(wrapper.text()).not.toContain('Se connecter');
    expect(wrapper.get('[data-testid="user-email"]').text()).toBe('claire@example.org');
    const buttons = wrapper.findAll('button');
    expect(buttons.map((b) => b.text())).toEqual(['Mon espace', 'Déconnexion']);
    await buttons[1].trigger('click');
    expect(logout).toHaveBeenCalledOnce();
  });

  test('« Mon espace » est actif et mène à /mon-espace', async () => {
    state.authenticated = true;
    state.profile = { email: 'claire@example.org' };
    push.mockClear();
    const button = mount(AppHeader).findAll('button')[0];
    expect(button.attributes('disabled')).toBeUndefined();
    await button.trigger('click');
    expect(push).toHaveBeenCalledWith('/mon-espace');
  });

  test("aucun bouton tant que l'état de connexion est inconnu", () => {
    state.ready = false;
    expect(mount(AppHeader).findAll('button')).toHaveLength(0);
  });

  test("le logo ramène à l'accueil vide", async () => {
    const before = homeResets.value;
    const wrapper = mount(AppHeader);

    const logo = wrapper.get('a.ds-brand');
    expect(logo.text()).toBe('DataShare');
    expect(logo.attributes('href')).toBe('/');
    await logo.trigger('click');

    expect(push).toHaveBeenCalledWith('/');
    expect(homeResets.value).toBe(before + 1);
  });
});
