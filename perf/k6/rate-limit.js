// Vérifie que la limite de requêtes par adresse IP de l'API protège le téléchargement.
// Seau Bucket4j : 120 jetons, rechargés en continu à 2/s (120/min). À 10 requêtes/s pendant
// 30 s depuis une seule IP (300 requêtes), environ 120 + 2 × 30 = 180 passent et ~120 reçoivent 429.
// Lancement : voir PERF.md.
import http from 'k6/http';
import { check } from 'k6';
import { Counter } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'https://localhost';
const TOKEN = __ENV.TOKEN; // lien existant, créé par exemple par download.js

const accepted = new Counter('accepted');
const limited = new Counter('limited');

export const options = {
  insecureSkipTLSVerify: true,
  scenarios: {
    burst: { executor: 'constant-arrival-rate', rate: 10, timeUnit: '1s', duration: '30s', preAllocatedVUs: 10 },
  },
  thresholds: {
    accepted: ['count<=190'], // la limite tient (~180 attendues)
    limited: ['count>=100'], // et les requêtes en trop reçoivent 429 (~120 attendues)
  },
};

export default function () {
  const res = http.get(`${BASE_URL}/api/v1/downloads/${TOKEN}`, {
    responseCallback: http.expectedStatuses(200, 429),
  });
  if (res.status === 200) accepted.add(1);
  if (res.status === 429) limited.add(1);
  check(res, {
    '200 ou 429': (r) => r.status === 200 || r.status === 429,
    'Retry-After sur 429': (r) => r.status !== 429 || r.headers['Retry-After'] !== undefined,
  });
}
