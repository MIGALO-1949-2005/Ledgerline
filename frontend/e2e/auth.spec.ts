import { expect, test } from '@playwright/test';
import { adminAccount, login } from './login';

test('un mauvais mot de passe est refusé, sans dire si c’est l’email ou le mot de passe', async ({ page }) => {
  await page.goto('/login');
  await page.getByLabel('Email').fill(adminAccount().email);
  await page.getByLabel('Mot de passe', { exact: true }).fill('pas-le-bon-mot-de-passe');
  await page.getByRole('button', { name: 'Se connecter' }).click();
  await expect(page.getByRole('alert')).toContainText('Email ou mot de passe incorrect.');
  await expect(page).toHaveURL(/\/login/);
});

// Le style complet (classes Tailwind) doit s'appliquer sur la vraie appli, avec la vraie politique de sécurité (CSP).
// Un jour, la feuille de style restait « pour l'impression » en ligne : la page n'avait plus que les couleurs.
test('la page de connexion est vraiment mise en forme (carte centrée)', async ({ page }) => {
  await page.goto('/login');
  const card = page.locator('section').filter({ has: page.getByRole('heading', { name: 'Connexion' }) });
  await expect(card).toHaveCSS('padding-top', '24px'); // p-6
  await expect(card).toHaveCSS('border-top-left-radius', '8px'); // rounded-lg
  await expect(page.locator('link[rel="stylesheet"]').first()).not.toHaveAttribute('media', 'print');
});

test('sans connexion, une page protégée renvoie à la connexion', async ({ page }) => {
  await page.goto('/invoices');
  await expect(page).toHaveURL(/\/login\?returnUrl=%2Finvoices/);
});

test('l’admin se connecte, arrive sur le tableau de bord, puis se déconnecte', async ({ page }) => {
  await login(page);
  await expect(page).toHaveURL(/\/dashboard/);
  await expect(page.getByRole('heading', { name: /Finances/ })).toBeVisible();
  await page.getByRole('button', { name: 'Se déconnecter' }).click();
  await expect(page).toHaveURL(/\/login/);
  // Le cookie est effacé : revenir en arrière ne rouvre pas la session.
  await page.goto('/dashboard');
  await expect(page).toHaveURL(/\/login/);
});
