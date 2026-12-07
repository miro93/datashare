import { getAccessToken, useAuth } from '@/auth/auth';
import { config } from '@/config';

/** Réponse d'un dépôt réussi (schéma FileCreated de docs/openapi.yaml). */
export interface FileCreated {
  token: string;
  downloadUrl: string;
  name: string;
  size: number;
  expiresAt: string;
}

export interface UploadOptions {
  /** Absent : le fichier n'est pas protégé. */
  password?: string;
  expiresInDays: number;
  /** Réservés aux utilisateurs connectés. */
  tags?: string[];
}

export type UploadErrorKind =
  'too-large' | 'forbidden-type' | 'infected' | 'antivirus-down' | 'too-many-uploads' | 'session-expired' | 'failed';

export class UploadError extends Error {
  constructor(
    readonly kind: UploadErrorKind,
    /** Délai avant un nouvel essai, pour « too-many-uploads ». */
    readonly retryAfterSeconds?: number,
  ) {
    super(kind);
  }
}

export interface UploadHandle {
  /** Rejetée par une UploadError, ou par une DOMException « AbortError » après abort(). */
  promise: Promise<FileCreated>;
  abort(): void;
}

const KINDS: Record<number, UploadErrorKind> = {
  401: 'session-expired',
  413: 'too-large',
  415: 'forbidden-type',
  422: 'infected',
  429: 'too-many-uploads',
  503: 'antivirus-down',
};

function errorOf(xhr: XMLHttpRequest): UploadError {
  const kind = KINDS[xhr.status] ?? 'failed';
  const retryAfter =
    kind === 'too-many-uploads' ? Number(xhr.getResponseHeader('Retry-After')) || undefined : undefined;
  return new UploadError(kind, retryAfter);
}

const aborted = () => new DOMException('Envoi annulé', 'AbortError');

/**
 * Dépose un fichier. XMLHttpRequest plutôt que fetch : c'est le seul moyen de suivre la
 * progression de l'envoi, utile pour un fichier qui peut peser 1 Go.
 */
export function uploadFile(file: File, options: UploadOptions, onProgress: (percent: number) => void): UploadHandle {
  let xhr: XMLHttpRequest | null = null;
  let cancelled = false;

  // Lu avant toute attente : l'état de connexion au moment où l'utilisateur a cliqué.
  const signedIn = useAuth().state.authenticated;

  const promise = (async () => {
    const token = await getAccessToken();
    if (cancelled) throw aborted();
    // Session expirée entre-temps : on n'envoie pas en anonyme un fichier que l'utilisateur
    // croit déposer sur son compte. Des tags supposent aussi un compte, même si l'état a déjà basculé.
    if ((signedIn || options.tags?.length) && !token) throw new UploadError('session-expired');

    const form = new FormData();
    form.append('file', file);
    if (options.password) form.append('password', options.password);
    form.append('expiresInDays', String(options.expiresInDays));
    for (const tag of options.tags ?? []) form.append('tags', tag);

    return new Promise<FileCreated>((resolve, reject) => {
      const request = new XMLHttpRequest();
      xhr = request;
      request.open('POST', `${config.apiUrl}/files`);
      if (token) request.setRequestHeader('Authorization', `Bearer ${token}`);
      request.upload.onprogress = (event) => {
        if (event.lengthComputable) onProgress(Math.floor((event.loaded / event.total) * 100));
      };
      request.onload = () => {
        if (request.status !== 201) {
          reject(errorOf(request));
          return;
        }
        // Un 201 au corps illisible (page d'un proxy, corps tronqué) ne doit pas laisser l'envoi bloqué.
        try {
          resolve(JSON.parse(request.responseText) as FileCreated);
        } catch {
          reject(new UploadError('failed'));
        }
      };
      request.onerror = () => reject(new UploadError('failed'));
      request.onabort = () => reject(aborted());
      request.send(form);
    });
  })();

  return {
    promise,
    abort() {
      cancelled = true;
      xhr?.abort();
    },
  };
}
