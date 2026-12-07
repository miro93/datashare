import { describe, expect, test } from 'vitest';

import { addTag, lowerCase, MAX_TAG_LENGTH, MAX_TAGS } from '@/utils/tags';

describe('addTag', () => {
  test('nettoie le tag et ignore un tag vide', () => {
    expect(addTag(['a'], '  factures  ')).toEqual({ tags: ['a', 'factures'] });
    expect(addTag(['a'], ' 　 ')).toEqual({ tags: ['a'] });
  });

  test('retire aussi les espaces insécables et le BOM, comme le serveur', () => {
    expect(addTag([], '\u00A0a\u202F')).toEqual({ tags: ['a'] });
    expect(addTag([], '\uFEFFb\uFEFF')).toEqual({ tags: ['b'] });
    expect(addTag(['a'], '\u00A0\u202F\uFEFF')).toEqual({ tags: ['a'] });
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

  test('compare les tags comme lower() de PostgreSQL, caractère par caractère', () => {
    // Issue #30 : sigma final grec et I pointé turc.
    expect(addTag(['ΟΔΟΣ'], 'οδοσ').error).toBe('Ce tag est déjà présent');
    expect(addTag(['İzmir'], 'izmir').error).toBe('Ce tag est déjà présent');
    expect(addTag(['İstanbul'], 'i̇stanbul').error).toBeUndefined();
  });

  test('met en minuscules comme le serveur', () => {
    expect(lowerCase('ΟΔΟΣ')).toBe('οδοσ');
    expect(lowerCase('İ')).toBe('i');
    expect(lowerCase('Été 😀')).toBe('été 😀');
  });
});
