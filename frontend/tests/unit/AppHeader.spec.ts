import { mount } from '@vue/test-utils';
import { beforeEach, describe, expect, test, vi } from 'vitest';
import { reactive } from 'vue';

import AppHeader from '@/components/AppHeader.vue';

const state = reactive({ ready: true, authenticated: false, profile: null as { email: string } | null });
const login = vi.fn();
const logout = vi.fn();

vi.mock('@/auth/auth', () => ({ useAuth: () => ({ state, login, logout }) }));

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
    expect(login).toHaveBeenCalledOnce();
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

  test("aucun bouton tant que l'état de connexion est inconnu", () => {
    state.ready = false;
    expect(mount(AppHeader).findAll('button')).toHaveLength(0);
  });
});
