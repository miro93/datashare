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
    // en bout. Inactif sauf si VITE_COVERAGE=true (voir le script test:e2e:coverage).
    istanbul({ include: 'src/*', extension: ['.ts', '.vue'], requireEnv: true }),
  ],
  server: {
    // Traefik (dans Docker) joint ce serveur : 127.0.0.1 en local, 0.0.0.0 en CI (VITE_DEV_HOST).
    host: process.env.VITE_DEV_HOST ?? '127.0.0.1',
    port: 5173,
    strictPort: true,
  },
  resolve: {
    alias: {
      '@': path.resolve(__dirname, './src'),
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
