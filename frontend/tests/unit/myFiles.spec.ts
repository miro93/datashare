import { afterEach, beforeEach, describe, expect, test, vi } from 'vitest';

import { deleteFile, listFiles, MyFilesError } from '@/api/myFiles';

vi.mock('@/config', () => ({ config: { apiUrl: 'https://datashare.test/api/v1' } }));

const auth = vi.hoisted(() => ({ getAccessToken: vi.fn() }));
vi.mock('@/auth/auth', () => ({ getAccessToken: auth.getAccessToken }));

const TOKEN = 'Xk3f9aQ2LmZp7RtVw0YbNg';

function respond(status: number, body?: unknown): ReturnType<typeof vi.fn> {
  const payload = body === undefined ? null : JSON.stringify(body);
  const fetchMock = vi.fn().mockResolvedValue(new Response(payload, { status }));
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

beforeEach(() => auth.getAccessToken.mockResolvedValue('jwt-123'));
afterEach(() => {
  vi.unstubAllGlobals();
  auth.getAccessToken.mockReset();
});

describe('listFiles', () => {
  test('envoie le jeton porteur et le filtre de statut', async () => {
    const files = [{ token: TOKEN, name: 'a.txt', status: 'expired' }];
    const fetchMock = respond(200, files);

    await expect(listFiles('expired')).resolves.toEqual(files);

    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toBe('https://datashare.test/api/v1/files?status=expired');
    expect(init.headers.Authorization).toBe('Bearer jwt-123');
  });

  test("sans jeton, la session est expirée et aucune requête n'est envoyée", async () => {
    auth.getAccessToken.mockResolvedValue(undefined);
    const fetchMock = respond(200, []);

    await expect(listFiles('all')).rejects.toMatchObject({ kind: 'session-expired' });
    expect(fetchMock).not.toHaveBeenCalled();
  });

  test('une réponse 401 devient « session-expired »', async () => {
    respond(401);
    await expect(listFiles('all')).rejects.toMatchObject({ kind: 'session-expired' });
  });

  test('une réponse 500 devient « failed »', async () => {
    respond(500);
    await expect(listFiles('all')).rejects.toMatchObject({ kind: 'failed' });
  });

  test('une panne réseau devient « failed »', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('réseau')));
    const error = await listFiles('all').catch((e: unknown) => e);
    expect(error).toBeInstanceOf(MyFilesError);
    expect(error).toMatchObject({ kind: 'failed' });
  });
});

describe('deleteFile', () => {
  test('supprime le fichier avec le jeton porteur et résout sur 204', async () => {
    const fetchMock = respond(204);

    await expect(deleteFile(TOKEN)).resolves.toBeUndefined();

    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toBe(`https://datashare.test/api/v1/files/${TOKEN}`);
    expect(init.method).toBe('DELETE');
    expect(init.headers.Authorization).toBe('Bearer jwt-123');
  });

  test('une réponse 404 devient « unknown »', async () => {
    respond(404);
    await expect(deleteFile(TOKEN)).rejects.toMatchObject({ kind: 'unknown' });
  });

  test("sans jeton, la session est expirée et aucune requête n'est envoyée", async () => {
    auth.getAccessToken.mockResolvedValue(undefined);
    const fetchMock = respond(204);

    await expect(deleteFile(TOKEN)).rejects.toMatchObject({ kind: 'session-expired' });
    expect(fetchMock).not.toHaveBeenCalled();
  });

  test('une réponse 401 devient « session-expired »', async () => {
    respond(401);
    await expect(deleteFile(TOKEN)).rejects.toMatchObject({ kind: 'session-expired' });
  });

  test('une réponse 500 devient « failed »', async () => {
    respond(500);
    await expect(deleteFile(TOKEN)).rejects.toMatchObject({ kind: 'failed' });
  });
});
