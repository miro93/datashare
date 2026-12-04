import { describe, expect, test } from 'vitest';

import { addTag, MAX_TAG_LENGTH, MAX_TAGS, sortTags } from '@/utils/tags';

describe('addTag', () => {
  test('nettoie le tag et ignore un tag vide', () => {
    expect(addTag(['a'], '  factures  ')).toEqual({ tags: ['a', 'factures'] });
    expect(addTag(['a'], ' 　 ')).toEqual({ tags: ['a'] });
  });

  test('refuse un doublon d’une autre casse', () => {
    const result = addTag(['Factures'], 'FACTURES');
    expect(result.tags).toEqual(['Factures']);
    expect(result.error).toBe('Ce tag est déjà présent');
  });

  test('compte un emoji comme un seul caractère', () => {
    expect(addTag([], '😀'.repeat(MAX_TAG_LENGTH)).error).toBeUndefined();
    expect(addTag([], '😀'.repeat(MAX_TAG_LENGTH + 1)).error).toBe('Un tag ne peut pas dépasser 30 caractères');
  });

  test('refuse une virgule, plus de 30 caractères, plus de 20 tags', () => {
    expect(addTag([], 'a,b').error).toBe('Un tag ne peut pas contenir de virgule');
    expect(addTag([], 'a'.repeat(31)).error).toBe('Un tag ne peut pas dépasser 30 caractères');
    const full = Array.from({ length: MAX_TAGS }, (_, i) => `t${i}`);
    expect(addTag(full, 'autre').error).toBe('Un fichier porte au plus 20 tags');
  });

  test('ne modifie pas le tableau reçu', () => {
    const tags = ['a'];
    addTag(tags, 'b');
    expect(tags).toEqual(['a']);
  });
});

describe('sortTags', () => {
  test('trie sans tenir compte de la casse', () => {
    expect(sortTags(['b', 'A', 'c', 'B2'])).toEqual(['A', 'b', 'B2', 'c']);
  });
});
