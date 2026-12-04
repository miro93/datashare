/** Règles des tags d'un fichier, alignées sur celles du serveur. */
export const MAX_TAGS = 20;
export const MAX_TAG_LENGTH = 30;

/** Retire les blancs de début et de fin, y compris les espaces Unicode (insécable, ponctuation large…). */
const trim = (value: string): string => value.replace(/^[\s\p{Zs}]+|[\s\p{Zs}]+$/gu, '');

/**
 * Ajoute un tag nettoyé à la liste. Sans modifier le tableau reçu : renvoie la nouvelle liste,
 * inchangée avec un message d'erreur si le tag est refusé. Un tag vide est ignoré sans erreur.
 */
export function addTag(tags: string[], raw: string): { tags: string[]; error?: string } {
  const tag = trim(raw);
  if (tag === '') return { tags };
  if (tag.includes(',')) return { tags, error: 'Un tag ne peut pas contenir de virgule' };
  // Points de code, pas unités UTF-16 : un emoji compte pour un caractère.
  if ([...tag].length > MAX_TAG_LENGTH)
    return { tags, error: `Un tag ne peut pas dépasser ${MAX_TAG_LENGTH} caractères` };
  const key = tag.toLowerCase();
  if (tags.some((existing) => existing.toLowerCase() === key)) return { tags, error: 'Ce tag est déjà présent' };
  if (tags.length >= MAX_TAGS) return { tags, error: `Un fichier porte au plus ${MAX_TAGS} tags` };
  return { tags: [...tags, tag] };
}

/** Tri sans tenir compte de la casse, comme le serveur. */
export function sortTags(tags: string[]): string[] {
  return [...tags].sort((a, b) => a.localeCompare(b, undefined, { sensitivity: 'base' }));
}
