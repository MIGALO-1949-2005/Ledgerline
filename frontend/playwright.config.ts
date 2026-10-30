import { defineConfig, devices } from '@playwright/test';

// Tests de bout en bout : un vrai navigateur (Chromium) pilote l'appli complète (Angular + Spring + PostgreSQL).
// Ils tournent dans la CI, sur l'appli démarrée par docker compose (job « Docker »).
// E2E_BASE_URL, E2E_EMAIL et E2E_PASSWORD viennent du .env de test de la CI : aucun mot de passe dans le code.
export default defineConfig({
  testDir: './e2e',
  timeout: 60_000,
  retries: process.env['CI'] ? 1 : 0,
  workers: 1, // les parcours partagent la même base : un à la fois
  reporter: process.env['CI'] ? [['list'], ['html', { open: 'never' }]] : 'list',
  use: {
    baseURL: process.env['E2E_BASE_URL'] ?? 'http://localhost:4200',
    locale: 'fr-FR',
    trace: 'retain-on-failure', // en cas d'échec : film pas à pas, téléchargeable depuis la CI
    screenshot: 'only-on-failure',
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
});
