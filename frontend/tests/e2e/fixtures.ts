import { test as base } from '@playwright/test';
import { randomUUID } from 'node:crypto';
import { mkdirSync, writeFileSync } from 'node:fs';
import path from 'node:path';

const coverageEnabled = process.env.VITE_COVERAGE === 'true';
const outputDir = path.join(process.cwd(), 'coverage', 'e2e', '.nyc_output');

type CoverageWindow = Window & {
  __coverage__?: unknown;
  collectIstanbulCoverage?: (json: string) => void;
};

/**
 * Quand la couverture est activée (VITE_COVERAGE=true), le code du front est instrumenté par
 * vite-plugin-istanbul : on récupère les compteurs de chaque page avant qu'elle ne soit quittée
 * (les scénarios passent par les pages de Keycloak) et à la fin du test.
 */
export const test = base.extend({
  context: async ({ context }, use) => {
    if (!coverageEnabled) {
      await use(context);
      return;
    }
    mkdirSync(outputDir, { recursive: true });
    await context.exposeFunction('collectIstanbulCoverage', (json: string) => {
      if (json) writeFileSync(path.join(outputDir, `playwright-${randomUUID()}.json`), json);
    });
    await context.addInitScript(() => {
      window.addEventListener('beforeunload', () => {
        const w = window as CoverageWindow;
        if (w.__coverage__) w.collectIstanbulCoverage?.(JSON.stringify(w.__coverage__));
      });
    });
    await use(context);
    for (const page of context.pages()) {
      await page
        .evaluate(() => {
          const w = window as CoverageWindow;
          if (w.__coverage__) w.collectIstanbulCoverage?.(JSON.stringify(w.__coverage__));
        })
        .catch(() => undefined);
    }
  },
});

export { expect } from '@playwright/test';
export type { Page } from '@playwright/test';
