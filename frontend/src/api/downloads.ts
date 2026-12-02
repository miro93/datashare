import { config } from '@/config';

/** Informations d'un lien de téléchargement (schéma DownloadInfo de docs/openapi.yaml). */
export interface DownloadInfo {
  name: string;
  mimeType: string;
  size: number;
  expiresAt: string;
  passwordProtected: boolean;
}

export type DownloadErrorKind = 'unknown' | 'expired' | 'wrong-password' | 'too-many-attempts' | 'failed';

export class DownloadError extends Error {
  constructor(
    readonly kind: DownloadErrorKind,
    /** Délai avant un nouvel essai, pour « too-many-attempts ». */
    readonly retryAfterSeconds?: number,
  ) {
    super(kind);
  }
}

const base = (token: string) => `${config.apiUrl}/downloads/${encodeURIComponent(token)}`;

function errorOf(response: Response): DownloadError {
  switch (response.status) {
    case 404:
      return new DownloadError('unknown');
    case 410:
      return new DownloadError('expired');
    case 403:
      return new DownloadError('wrong-password');
    case 429:
      return new DownloadError('too-many-attempts', Number(response.headers.get('Retry-After')) || undefined);
    default:
      return new DownloadError('failed');
  }
}

async function call(url: string, init?: RequestInit): Promise<Response> {
  let response: Response;
  try {
    response = await fetch(url, init);
  } catch {
    throw new DownloadError('failed');
  }
  if (!response.ok) throw errorOf(response);
  return response;
}

export async function fetchDownloadInfo(token: string): Promise<DownloadInfo> {
  return (await (await call(base(token))).json()) as DownloadInfo;
}

/**
 * Échange le mot de passe (si le fichier est protégé) contre un ticket à usage unique, et
 * renvoie l'adresse du contenu. Le mot de passe ne figure ainsi jamais dans une adresse.
 */
export async function requestDownloadUrl(token: string, password?: string): Promise<string> {
  const response = await call(`${base(token)}/tickets`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(password ? { password } : {}),
  });
  const { ticket } = (await response.json()) as { ticket: string };
  return `${base(token)}/content?ticket=${encodeURIComponent(ticket)}`;
}

/**
 * Lance le téléchargement par le navigateur lui-même : le fichier (jusqu'à 1 Go) n'est jamais
 * chargé en mémoire par la page. La réponse est une pièce jointe, la page reste donc affichée.
 */
export function startDownload(url: string): void {
  window.location.assign(url);
}
