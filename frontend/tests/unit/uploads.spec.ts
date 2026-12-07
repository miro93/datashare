import { afterEach, beforeEach, describe, expect, test, vi } from 'vitest';

import { UploadError, uploadFile, type FileCreated, type UploadOptions } from '@/api/uploads';

vi.mock('@/config', () => ({ config: { apiUrl: 'https://datashare.test/api/v1' } }));

const auth = vi.hoisted(() => ({ getAccessToken: vi.fn(), state: { authenticated: false } }));
vi.mock('@/auth/auth', () => ({ getAccessToken: auth.getAccessToken, useAuth: () => ({ state: auth.state }) }));

/** Faux XMLHttpRequest : garde la requête envoyée et laisse le test décider de la réponse. */
class FakeXhr {
  static last: FakeXhr;

  method = '';
  url = '';
  headers: Record<string, string> = {};
  body: FormData | null = null;
  status = 0;
  responseText = '';
  aborted = false;
  responseHeaders: Record<string, string> = {};
  upload: { onprogress: ((event: Partial<ProgressEvent>) => void) | null } = { onprogress: null };
  onload: (() => void) | null = null;
  onerror: (() => void) | null = null;
  onabort: (() => void) | null = null;

  constructor() {
    FakeXhr.last = this;
  }

  open(method: string, url: string): void {
    this.method = method;
    this.url = url;
  }

  setRequestHeader(name: string, value: string): void {
    this.headers[name] = value;
  }

  getResponseHeader(name: string): string | null {
    return this.responseHeaders[name] ?? null;
  }

  send(body: FormData): void {
    this.body = body;
  }

  abort(): void {
    this.aborted = true;
    this.onabort?.();
  }

  respond(status: number, body: unknown = {}, headers: Record<string, string> = {}): void {
    this.status = status;
    this.responseText = JSON.stringify(body);
    this.responseHeaders = headers;
    this.onload?.();
  }
}

const CREATED: FileCreated = {
  token: 'Xk3f9aQ2LmZp7RtVw0YbNg',
  downloadUrl: 'https://datashare.test/Xk3f9aQ2LmZp7RtVw0YbNg',
  name: 'compte-rendu.txt',
  size: 31,
  expiresAt: '2026-12-06T10:00:00Z',
};

const report = () => new File(['Bonjour, voici le compte rendu.'], 'compte-rendu.txt', { type: 'text/plain' });

/** Lance un envoi et attend que la requête soit partie (le JWT est demandé avant). */
async function start(options = { expiresInDays: 7 } as UploadOptions, onProgress = vi.fn()) {
  const handle = uploadFile(report(), options, onProgress);
  await vi.waitFor(() => expect(FakeXhr.last?.body).not.toBeNull());
  return { handle, xhr: FakeXhr.last, onProgress };
}

beforeEach(() => {
  FakeXhr.last = undefined as unknown as FakeXhr;
  vi.stubGlobal('XMLHttpRequest', FakeXhr);
  auth.getAccessToken.mockResolvedValue(undefined);
  auth.state.authenticated = false;
});

afterEach(() => vi.unstubAllGlobals());

describe('uploadFile', () => {
  test('envoie le fichier, le mot de passe et la durée en multipart vers /files', async () => {
    const { xhr } = await start({ password: 'secret123', expiresInDays: 3 });

    expect(xhr.method).toBe('POST');
    expect(xhr.url).toBe('https://datashare.test/api/v1/files');
    expect((xhr.body?.get('file') as File).name).toBe('compte-rendu.txt');
    expect(xhr.body?.get('password')).toBe('secret123');
    expect(xhr.body?.get('expiresInDays')).toBe('3');
  });

  test('ajoute un champ tags par tag', async () => {
    auth.state.authenticated = true;
    auth.getAccessToken.mockResolvedValue('jwt-alice');
    const { xhr } = await start({ expiresInDays: 7, tags: ['factures', '2026'] });

    expect(xhr.body?.getAll('tags')).toEqual(['factures', '2026']);
  });

  test("n'envoie pas de champ tags sans tag", async () => {
    const { xhr } = await start({ expiresInDays: 7 });

    expect(xhr.body?.has('tags')).toBe(false);
  });

  test("n'envoie pas de champ password sans mot de passe", async () => {
    const { xhr } = await start({ expiresInDays: 7 });

    expect(xhr.body?.has('password')).toBe(false);
  });

  test("joint le JWT quand l'utilisateur est connecté", async () => {
    auth.state.authenticated = true;
    auth.getAccessToken.mockResolvedValue('jeton.jwt');

    const { xhr } = await start();

    expect(xhr.headers.Authorization).toBe('Bearer jeton.jwt');
  });

  test("n'envoie pas d'en-tête Authorization sinon", async () => {
    const { xhr } = await start();

    expect(xhr.headers).not.toHaveProperty('Authorization');
  });

  test('remonte la progression en pourcentage entier', async () => {
    const { xhr, onProgress } = await start();

    xhr.upload.onprogress?.({ loaded: 50, total: 200, lengthComputable: true });
    xhr.upload.onprogress?.({ loaded: 1, total: 3, lengthComputable: true });

    expect(onProgress).toHaveBeenNthCalledWith(1, 25);
    expect(onProgress).toHaveBeenNthCalledWith(2, 33);
  });

  test('renvoie le fichier créé sur une réponse 201', async () => {
    const { handle, xhr } = await start();

    xhr.respond(201, CREATED);

    await expect(handle.promise).resolves.toEqual(CREATED);
  });

  test.each([
    [413, 'too-large'],
    [415, 'forbidden-type'],
    [422, 'infected'],
    [503, 'antivirus-down'],
    [401, 'session-expired'],
    [400, 'failed'],
    [500, 'failed'],
  ])('associe le statut %i au genre « %s »', async (status, kind) => {
    const { handle, xhr } = await start();

    xhr.respond(status);

    await expect(handle.promise).rejects.toMatchObject({ kind });
  });

  test('associe 429 à « too-many-uploads » avec le délai Retry-After', async () => {
    const { handle, xhr } = await start();

    xhr.respond(429, {}, { 'Retry-After': '120' });

    const error = await handle.promise.catch((e: unknown) => e);
    expect(error).toBeInstanceOf(UploadError);
    expect(error).toMatchObject({ kind: 'too-many-uploads', retryAfterSeconds: 120 });
  });

  test('un 201 au corps illisible donne « failed » au lieu de bloquer', async () => {
    // Issue #14 : page HTML d'un proxy, ou corps tronqué.
    const { handle, xhr } = await start();
    xhr.status = 201;
    xhr.responseText = '<html>Bad gateway</html>';
    xhr.onload?.();

    await expect(handle.promise).rejects.toMatchObject({ kind: 'failed' });
  });

  test('une coupure réseau donne « failed »', async () => {
    const { handle, xhr } = await start();

    xhr.onerror?.();

    await expect(handle.promise).rejects.toMatchObject({ kind: 'failed' });
  });

  test('abort() annule la requête et rejette par AbortError', async () => {
    const { handle, xhr } = await start();

    handle.abort();

    expect(xhr.aborted).toBe(true);
    await expect(handle.promise).rejects.toMatchObject({ name: 'AbortError' });
  });

  test("abort() avant le départ de la requête empêche l'envoi", async () => {
    const handle = uploadFile(report(), { expiresInDays: 7 }, vi.fn());
    handle.abort();

    await expect(handle.promise).rejects.toMatchObject({ name: 'AbortError' });
    expect(FakeXhr.last?.body ?? null).toBeNull();
  });

  test("n'envoie rien si la session a expiré entre-temps", async () => {
    auth.state.authenticated = true;
    auth.getAccessToken.mockResolvedValue(undefined);

    const handle = uploadFile(report(), { expiresInDays: 7 }, vi.fn());

    await expect(handle.promise).rejects.toMatchObject({ kind: 'session-expired' });
    expect(FakeXhr.last ?? null).toBeNull();
  });

  test("n'envoie pas en anonyme des tags d'une session perdue", async () => {
    // Le formulaire avait des tags, donc un utilisateur connecté, mais l'état a basculé avant le clic.
    auth.state.authenticated = false;
    auth.getAccessToken.mockResolvedValue(undefined);

    const handle = uploadFile(report(), { expiresInDays: 7, tags: ['factures'] }, vi.fn());

    await expect(handle.promise).rejects.toMatchObject({ kind: 'session-expired' });
    expect(FakeXhr.last ?? null).toBeNull();
  });
});
