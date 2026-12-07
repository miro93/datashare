// Test de charge du téléchargement par lien (US02), à travers Traefik en HTTPS.
// Chaque itération suit le parcours d'un destinataire : métadonnées du lien → ticket → contenu.
// Lancement et interprétation : voir PERF.md.
import http from 'k6/http';
import crypto from 'k6/crypto';
import { check, fail } from 'k6';
import { Trend } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'https://localhost';
const FILE_SIZE = Number(__ENV.FILE_SIZE_MB || 10) * 1024 * 1024;

// Contenu aléatoire : ni compressible ni mis en cache ; généré une fois, à l'initialisation.
const payload = crypto.randomBytes(FILE_SIZE);

// Débit de chaque téléchargement, en Mo/s : indépendant de la taille du fichier, contrairement
// à une durée. Le budget est par destinataire, la bande passante totale étant partagée.
const downloadRate = new Trend('download_rate_mbps');

export const options = {
  insecureSkipTLSVerify: true, // certificat auto-signé de l'environnement de développement
  scenarios: {
    download: {
      executor: 'ramping-vus',
      stages: [
        { duration: '30s', target: 10 },
        { duration: '1m', target: 10 },
        { duration: '30s', target: 25 },
        { duration: '1m', target: 25 },
        { duration: '30s', target: 0 },
      ],
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
    'http_req_duration{step:metadata}': ['p(95)<200'],
    'http_req_duration{step:ticket}': ['p(95)<300'],
    // 95 % des téléchargements à 2 Mo/s ou plus, avec 25 destinataires simultanés.
    download_rate_mbps: ['p(5)>=2'],
    checks: ['rate>0.99'],
  },
};

// Dépôt anonyme du fichier de test, une seule fois avant la charge.
export function setup() {
  const res = http.post(`${BASE_URL}/api/v1/files`, {
    file: http.file(payload, 'perf-10mo.bin', 'application/octet-stream'),
  });
  if (res.status !== 201) {
    fail(`dépôt du fichier de test refusé : ${res.status} ${res.body}`);
  }
  return { token: res.json('token') };
}

export default function ({ token }) {
  const api = `${BASE_URL}/api/v1/downloads/${token}`;

  const meta = http.get(api, { tags: { step: 'metadata' } });
  check(meta, { 'métadonnées 200': (r) => r.status === 200 });

  const ticket = http.post(`${api}/tickets`, '{}', {
    headers: { 'Content-Type': 'application/json' },
    tags: { step: 'ticket' },
  });
  if (!check(ticket, { 'ticket 201': (r) => r.status === 201 })) {
    return;
  }

  // Le corps est lu en entier puis jeté : on mesure le transfert, pas la mémoire de k6.
  const content = http.get(`${api}/content?ticket=${encodeURIComponent(ticket.json('ticket'))}`, {
    responseType: 'none',
    tags: { step: 'content' },
  });
  const complete = check(content, {
    'contenu 200': (r) => r.status === 200,
    'taille complète': (r) => Number(r.headers['Content-Length']) === FILE_SIZE,
  });
  if (complete) {
    downloadRate.add(FILE_SIZE / (1024 * 1024) / (content.timings.duration / 1000));
  }
}
