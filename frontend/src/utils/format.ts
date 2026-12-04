const UNITS = ['o', 'Ko', 'Mo', 'Go'];
const number = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 1 });

/** Taille lisible, comme dans les maquettes : « 2,6 Mo ». */
export function formatSize(bytes: number): string {
  let value = bytes;
  let unit = 0;
  while (value >= 1024 && unit < UNITS.length - 1) {
    value /= 1024;
    unit++;
  }
  return `${number.format(value)} ${UNITS[unit]}`;
}

export interface ExpiryNotice {
  /** « warning » quand l'échéance est proche (aujourd'hui ou demain). */
  tone: 'info' | 'warning';
  text: string;
}

const startOfDay = (date: Date) => new Date(date.getFullYear(), date.getMonth(), date.getDate()).getTime();

/** Jours de calendrier restants avant l'échéance (0 ou moins : aujourd'hui). */
const daysUntil = (expiresAt: string, now: Date) =>
  Math.round((startOfDay(new Date(expiresAt)) - startOfDay(now)) / 86_400_000);

/** Message d'expiration d'un lien encore valide, compté en jours de calendrier. */
export function expiryNotice(expiresAt: string, now = new Date()): ExpiryNotice {
  const days = daysUntil(expiresAt, now);
  if (days <= 0) return { tone: 'warning', text: "Ce fichier expirera aujourd'hui." };
  if (days === 1) return { tone: 'warning', text: 'Ce fichier expirera demain.' };
  return { tone: 'info', text: `Ce fichier expirera dans ${days} jours.` };
}

/** Échéance courte d'une ligne de liste : « expire aujourd'hui », « expire demain », « expire dans 3 jours ». */
export function expiryShort(expiresAt: string, now = new Date()): string {
  const days = daysUntil(expiresAt, now);
  if (days <= 0) return "expire aujourd'hui";
  if (days === 1) return 'expire demain';
  return `expire dans ${days} jours`;
}

const sentDate = new Intl.DateTimeFormat('fr-FR', { day: 'numeric', month: 'short' });

/** Date d'envoi d'une ligne de liste : « 3 déc. ». */
export function formatSentDate(iso: string): string {
  return sentDate.format(new Date(iso));
}

/** Taille maximale d'un fichier déposé : 1 Go, même unité que formatSize. */
export const MAX_UPLOAD_BYTES = 1024 ** 3;

/** Libellé d'une durée de validité dans la liste « Expiration » : « Une journée », « 3 jours », « Une semaine ». */
export function lifetimeOption(days: number): string {
  const text = lifetimeText(days);
  return text.charAt(0).toUpperCase() + text.slice(1);
}

/** Durée de validité dans une phrase : « une journée », « 3 jours », « une semaine ». */
export function lifetimeText(days: number): string {
  if (days === 1) return 'une journée';
  if (days === 7) return 'une semaine';
  return `${days} jours`;
}

/** Délai avant un nouvel essai, d'après l'en-tête Retry-After : « dans 3 minutes ». */
export function retryDelay(seconds?: number): string {
  if (!seconds) return 'plus tard';
  const minutes = Math.ceil(seconds / 60);
  return minutes > 1 ? `dans ${minutes} minutes` : 'dans une minute';
}
