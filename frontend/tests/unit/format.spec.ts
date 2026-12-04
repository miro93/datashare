import { describe, expect, test } from 'vitest';

import {
  expiryNotice,
  expiryShort,
  formatSentDate,
  formatSize,
  lifetimeOption,
  lifetimeText,
  MAX_UPLOAD_BYTES,
  retryDelay,
} from '@/utils/format';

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

describe('lifetimeOption', () => {
  test.each([
    [1, 'Une journée'],
    [3, '3 jours'],
    [6, '6 jours'],
    [7, 'Une semaine'],
  ])('%i jour(s) → « %s »', (days, label) => {
    expect(lifetimeOption(days)).toBe(label);
  });
});

describe('lifetimeText', () => {
  test.each([
    [1, 'une journée'],
    [2, '2 jours'],
    [6, '6 jours'],
    [7, 'une semaine'],
  ])('%i jour(s) → « %s »', (days, text) => {
    expect(lifetimeText(days)).toBe(text);
  });
});

describe('retryDelay', () => {
  test.each([
    [undefined, 'plus tard'],
    [30, 'dans une minute'],
    [60, 'dans une minute'],
    [125, 'dans 3 minutes'],
  ])('%s s → « %s »', (seconds, text) => {
    expect(retryDelay(seconds)).toBe(text);
  });
});

test('la limite de dépôt est de 1 Go', () => {
  expect(MAX_UPLOAD_BYTES).toBe(1024 ** 3);
});

describe('formatSentDate', () => {
  test('affiche le jour et le mois abrégé : « 3 déc. »', () => {
    expect(formatSentDate('2026-12-03T10:00:00Z')).toBe('3 déc.');
  });
});

describe('expiryShort', () => {
  const now = new Date(2026, 11, 2, 15, 0);

  test.each([
    [new Date(2026, 11, 2, 23, 0), "expire aujourd'hui"],
    [new Date(2026, 11, 3, 9, 0), 'expire demain'],
    [new Date(2026, 11, 5, 9, 0), 'expire dans 3 jours'],
  ])('%s → %s', (expiresAt, expected) => {
    expect(expiryShort(expiresAt.toISOString(), now)).toBe(expected);
  });
});
