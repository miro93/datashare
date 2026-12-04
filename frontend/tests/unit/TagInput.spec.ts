import { mount } from '@vue/test-utils';
import { describe, expect, test } from 'vitest';

import TagInput from '@/components/TagInput.vue';

function mountInput(modelValue: string[] = []) {
  return mount(TagInput, { props: { modelValue, label: 'Tags (optionnel)' }, attachTo: document.body });
}

const field = (w: ReturnType<typeof mountInput>) => w.get('input');
const lastEmitted = (w: ReturnType<typeof mountInput>) => w.emitted('update:modelValue')?.at(-1)?.[0];
const draft = (w: ReturnType<typeof mountInput>) => (field(w).element as HTMLInputElement).value;

describe('TagInput', () => {
  test('ajoute un tag avec Entrée et avec la virgule', async () => {
    const w = mountInput();
    await field(w).setValue('factures');
    await field(w).trigger('keydown', { key: 'Enter' });
    expect(lastEmitted(w)).toEqual(['factures']);

    await w.setProps({ modelValue: ['factures'] });
    await field(w).setValue('2026');
    await field(w).setValue('2026,');
    expect(lastEmitted(w)).toEqual(['factures', '2026']);
    expect(draft(w)).toBe('');
  });

  test('découpe le texte à la virgule, même sans événement clavier (clavier Android, collage)', async () => {
    const w = mountInput();
    // Sur Android, la touche virgule arrive en keydown « Unidentified » : seul l'événement input compte.
    await field(w).setValue('a,b');
    expect(lastEmitted(w)).toEqual(['a']);
    expect(draft(w)).toBe('b');
  });

  test('ajoute chaque tag complet d’un texte collé', async () => {
    const w = mountInput();
    await field(w).setValue('a, b,');
    expect(lastEmitted(w)).toEqual(['a', 'b']);
    expect(draft(w)).toBe('');
  });

  test('s’arrête au premier tag refusé du texte collé et le laisse dans le champ', async () => {
    const w = mountInput();
    const tooLong = 'x'.repeat(31);
    await field(w).setValue(`a,${tooLong},c`);
    expect(lastEmitted(w)).toEqual(['a']);
    expect(draft(w)).toBe(`${tooLong},c`);
    expect(w.get('[role="alert"]').text()).toBe('Un tag ne peut pas dépasser 30 caractères');
  });

  test('ignore Entrée pendant une composition (IME)', async () => {
    const w = mountInput();
    await field(w).setValue('にほん');
    await field(w).trigger('keydown', { key: 'Enter', isComposing: true });
    expect(w.emitted('update:modelValue')).toBeUndefined();
    expect(draft(w)).toBe('にほん');
  });

  test('Retour arrière qui retire un tag efface l’erreur', async () => {
    const w = mountInput(['a']);
    await field(w).setValue('x'.repeat(31));
    await field(w).trigger('keydown', { key: 'Enter' });
    expect(w.find('[role="alert"]').exists()).toBe(true);
    // Champ vidé sans événement input, pour isoler l'effet du Retour arrière.
    (w.vm as unknown as { draft: string }).draft = '';
    await field(w).trigger('keydown', { key: 'Backspace' });
    expect(lastEmitted(w)).toEqual([]);
    expect(w.find('[role="alert"]').exists()).toBe(false);
  });

  test('expose les tags comme une liste', () => {
    const w = mountInput(['a']);
    expect(w.get('ul').attributes('role')).toBe('list');
  });

  test('retire un tag avec son bouton ×', async () => {
    const w = mountInput(['a', 'b']);
    await w.get('button[aria-label="Retirer le tag a"]').trigger('click');
    expect(lastEmitted(w)).toEqual(['b']);
  });

  test('retire le dernier tag avec Retour arrière dans un champ vide', async () => {
    const w = mountInput(['a', 'b']);
    await field(w).trigger('keydown', { key: 'Backspace' });
    expect(lastEmitted(w)).toEqual(['a']);
  });

  test('ne retire rien avec Retour arrière si le champ contient du texte', async () => {
    const w = mountInput(['a']);
    await field(w).setValue('x');
    await field(w).trigger('keydown', { key: 'Backspace' });
    expect(w.emitted('update:modelValue')).toBeUndefined();
  });

  test('affiche l’erreur de règle sous le champ', async () => {
    const w = mountInput();
    await field(w).setValue('a'.repeat(31));
    await field(w).trigger('keydown', { key: 'Enter' });
    expect(w.get('[role="alert"]').text()).toBe('Un tag ne peut pas dépasser 30 caractères');
    expect(w.emitted('update:modelValue')).toBeUndefined();
  });

  test('associe le libellé au champ', () => {
    const w = mountInput();
    const id = field(w).attributes('id');
    expect(w.get('label').attributes('for')).toBe(id);
    expect(w.get('label').text()).toBe('Tags (optionnel)');
  });

  test('commitPending ajoute le texte tapé', async () => {
    const w = mountInput(['a']);
    await field(w).setValue('b');
    expect((w.vm as unknown as { commitPending(): boolean }).commitPending()).toBe(true);
    expect(lastEmitted(w)).toEqual(['a', 'b']);
  });

  test('commitPending renvoie true sans texte et false avec un texte invalide', async () => {
    const w = mountInput();
    const vm = w.vm as unknown as { commitPending(): boolean };
    expect(vm.commitPending()).toBe(true);
    await field(w).setValue('x'.repeat(31));
    expect(vm.commitPending()).toBe(false);
    await w.vm.$nextTick();
    expect(w.find('[role="alert"]').exists()).toBe(true);
  });
});
