import { getAccessToken } from '@/auth/auth';
import { config } from '@/config';

/** Fichier de l'utilisateur connecté (schéma FileSummary de docs/openapi.yaml). */
export interface FileSummary {
  token: string;
  name: string;
  size: number;
  uploadedAt: string;
  expiresAt: string;
  status: 'active' | 'expired';
  passwordProtected: boolean;
  tags: string[];
  downloadUrl?: string;
}

export type FileStatusFilter = 'all' | 'active' | 'expired';

export type MyFilesErrorKind = 'session-expired' | 'unknown' | 'failed';

export class MyFilesError extends Error {
  constructor(readonly kind: MyFilesErrorKind) {
    super(kind);
  }
}

function errorOf(response: Response): MyFilesError {
  switch (response.status) {
    case 401:
      return new MyFilesError('session-expired');
    case 404:
      return new MyFilesError('unknown');
    default:
      return new MyFilesError('failed');
  }
}

/** Appelle l'API avec le jeton de l'utilisateur ; sans jeton, la session est considérée expirée. */
async function call(url: string, method: 'GET' | 'DELETE'): Promise<Response> {
  const token = await getAccessToken();
  if (!token) throw new MyFilesError('session-expired');
  let response: Response;
  try {
    response = await fetch(url, { method, headers: { Authorization: `Bearer ${token}` } });
  } catch {
    throw new MyFilesError('failed');
  }
  if (!response.ok) throw errorOf(response);
  return response;
}

export async function listFiles(status: FileStatusFilter): Promise<FileSummary[]> {
  const response = await call(`${config.apiUrl}/files?status=${status}`, 'GET');
  return (await response.json()) as FileSummary[];
}

export async function deleteFile(token: string): Promise<void> {
  await call(`${config.apiUrl}/files/${encodeURIComponent(token)}`, 'DELETE');
}
