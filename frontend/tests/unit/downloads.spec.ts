import { afterEach, describe, expect, test, vi } from 'vitest';

import { DownloadError, fetchDownloadInfo, requestDownloadUrl } from '@/api/downloads';

vi.mock('@/config', () => ({ config: { apiUrl: 'https://datashare.test/api/v1' } }));

const TOKEN = 'Xk3f9aQ2LmZp7RtVw0YbNg';

function respond(status: number, body: unknown = {}, headers: Record<string, string> = {}): ReturnType<typeof vi.fn> {
  const fetchMock = vi.fn().mockResolvedValue(new Response(JSON.stringify(body), { status, headers }));
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

afterEach(() => vi.unstubAllGlobals());

describe('fetchDownloadInfo', () => {
  test('lit les métadonnées du lien', async () => {
    const info = {
      name: 'a.txt',
      mimeType: 'text/plain',
      size: 31,
      expiresAt: '2026-12-05T10:00:00Z',
      passwordProtected: false,
    };
    const fetchMock = respond(200, info);

    await expect(fetchDownloadInfo(TOKEN)).resolves.toEqual(info);
    expect(fetchMock.mock.calls[0][0]).toBe(`https://datashare.test/api/v1/downloads/${TOKEN}`);
  });

  test.each([
    [404, 'unknown'],
    [410, 'expired'],
    [500, 'failed'],
  ])('une réponse %d devient une erreur « %s »', async (status, kind) => {
    respond(status);
    await expect(fetchDownloadInfo(TOKEN)).rejects.toMatchObject({ kind });
  });

  test('une panne réseau devient une erreur « failed »', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('réseau')));
    await expect(fetchDownloadInfo(TOKEN)).rejects.toBeInstanceOf(DownloadError);
  });
});

describe('requestDownloadUrl', () => {
  test("échange le mot de passe contre un ticket et renvoie l'adresse du contenu", async () => {
    const fetchMock = respond(201, { ticket: 'un+ticket', expiresAt: '2026-12-02T10:05:00Z' });

    const url = await requestDownloadUrl(TOKEN, 'secret123');

    expect(url).toBe(`https://datashare.test/api/v1/downloads/${TOKEN}/content?ticket=un%2Bticket`);
    const [calledUrl, init] = fetchMock.mock.calls[0];
    expect(calledUrl).toBe(`https://datashare.test/api/v1/downloads/${TOKEN}/tickets`);
    expect(init.method).toBe('POST');
    expect(JSON.parse(init.body)).toEqual({ password: 'secret123' });
    // Le mot de passe voyage dans le corps de la requête, jamais dans une adresse.
    expect(url).not.toContain('secret123');
    expect(calledUrl).not.toContain('secret123');
  });

  test('sans mot de passe, le corps est vide', async () => {
    const fetchMock = respond(201, { ticket: 't' });
    await requestDownloadUrl(TOKEN);
    expect(JSON.parse(fetchMock.mock.calls[0][1].body)).toEqual({});
  });

  test('un mot de passe incorrect est signalé', async () => {
    respond(403);
    await expect(requestDownloadUrl(TOKEN, 'mauvais1')).rejects.toMatchObject({ kind: 'wrong-password' });
  });

  test("trop d'essais : le délai d'attente est transmis", async () => {
    respond(429, {}, { 'Retry-After': '540' });
    await expect(requestDownloadUrl(TOKEN, 'mauvais1')).rejects.toMatchObject({
      kind: 'too-many-attempts',
      retryAfterSeconds: 540,
    });
  });
});
