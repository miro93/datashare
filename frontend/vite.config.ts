import legacy from '@vitejs/plugin-legacy';
import vue from '@vitejs/plugin-vue';
import path from 'path';
import istanbul from 'vite-plugin-istanbul';
import { defineConfig } from 'vitest/config';

// https://vitejs.dev/config/
export default defineConfig({
  plugins: [
    vue(),
    legacy(),
    // Instrumente le code servi au navigateur pour mesurer la couverture des scénarios de bout
    // en bout. Chargé seulement si VITE_COVERAGE=true (voir le script test:e2e:coverage) : même
    // inactif, le plugin force build.sourcemap à true, y compris pour le build de production.
    ...(process.env.VITE_COVERAGE === 'true' ? [istanbul({ include: 'src/*', extension: ['.ts', '.vue'] })] : []),
  ],
  server: {
    // Traefik (dans Docker) joint ce serveur : 127.0.0.1 en local, 0.0.0.0 en CI (VITE_DEV_HOST).
    host: process.env.VITE_DEV_HOST ?? '127.0.0.1',
    port: 5173,
    strictPort: true,
  },
  build: {
    rolldownOptions: {
      treeshake: {
        // @ionic/vue importe les 80 composants d'@ionic/core, qui ne se déclare pas sans effets de
        // bord : sans cette règle, tous sont embarqués, même inutilisés (~1 Mo). Un composant utilisé
        // reste inclus, avec son enregistrement (defineCustomElement appelé par @ionic/vue).
        moduleSideEffects: (id) => !id.includes('/node_modules/@ionic/core/components/') || id.endsWith('.css'),
      },
    },
  },
  resolve: {
    alias: {
      '@': path.resolve(import.meta.dirname, './src'),
    },
  },
  test: {
    globals: true,
    environment: 'jsdom',
    // Playwright e2e specs live in tests/e2e.
    include: ['tests/unit/**/*.spec.{js,ts}'],
    coverage: {
      provider: 'v8',
      include: ['src/**/*.{ts,vue}'],
      exclude: ['src/**/*.d.ts'],
      reporter: ['text-summary', 'html', 'lcov', 'json-summary'],
      reportsDirectory: 'coverage/unit',
    },
  },
});
