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

/** Message d'expiration d'un lien encore valide, compté en jours de calendrier. */
export function expiryNotice(expiresAt: string, now = new Date()): ExpiryNotice {
  const days = Math.round((startOfDay(new Date(expiresAt)) - startOfDay(now)) / 86_400_000);
  if (days <= 0) return { tone: 'warning', text: "Ce fichier expirera aujourd'hui." };
  if (days === 1) return { tone: 'warning', text: 'Ce fichier expirera demain.' };
  return { tone: 'info', text: `Ce fichier expirera dans ${days} jours.` };
}
