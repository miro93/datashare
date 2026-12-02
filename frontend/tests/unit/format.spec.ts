import { describe, expect, test } from 'vitest';

import { expiryNotice, formatSize } from '@/utils/format';

describe('formatSize', () => {
  test.each([
    [0, '0 o'],
    [31, '31 o'],
    [1024, '1 Ko'],
    [2_726_298, '2,6 Mo'],
    [1024 ** 3, '1 Go'],
    [5 * 1024 ** 4, '5 120 Go'],
  ])('%d octets → %s', (bytes, expected) => {
    // Intl sépare les milliers par une espace insécable.
    expect(formatSize(bytes).replace(/\s/g, ' ')).toBe(expected);
  });
});

describe('expiryNotice', () => {
  const now = new Date(2026, 11, 2, 17, 30);

  test('dans plusieurs jours : information', () => {
    expect(expiryNotice(new Date(2026, 11, 5, 9, 0).toISOString(), now)).toEqual({
      tone: 'info',
      text: 'Ce fichier expirera dans 3 jours.',
    });
  });

  test('le lendemain : avertissement, même à plus de 24 heures', () => {
    expect(expiryNotice(new Date(2026, 11, 3, 23, 0).toISOString(), now)).toEqual({
      tone: 'warning',
      text: 'Ce fichier expirera demain.',
    });
  });

  test('le jour même : avertissement', () => {
    expect(expiryNotice(new Date(2026, 11, 2, 23, 0).toISOString(), now)).toEqual({
      tone: 'warning',
      text: "Ce fichier expirera aujourd'hui.",
    });
  });
});
