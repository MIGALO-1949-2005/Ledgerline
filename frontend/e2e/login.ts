import { Page, expect } from '@playwright/test';

// Identifiants du compte admin de test, lus dans l'environnement (jamais écrits dans le code).
export function adminAccount() {
  const email = process.env['E2E_EMAIL'];
  const password = process.env['E2E_PASSWORD'];
  if (!email || !password) {
    throw new Error('E2E_EMAIL et E2E_PASSWORD doivent être définis (voir .github/workflows/ci.yml).');
  }
  return { email, password };
}

export async function login(page: Page) {
  const { email, password } = adminAccount();
  await page.goto('/login');
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Mot de passe', { exact: true }).fill(password);
  await page.getByRole('button', { name: 'Se connecter' }).click();
  await expect(page.getByRole('button', { name: 'Se déconnecter' })).toBeVisible();
}

// Un suffixe unique : chaque exécution crée ses propres données, sans gêner les autres.
export const RUN = Date.now().toString(36).toUpperCase();
