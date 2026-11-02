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
test('la page de connexion est vraiment mise en forme (écran partagé)', async ({ page }) => {
  await page.goto('/login');
  const form = page.locator('section').filter({ has: page.getByRole('heading', { name: 'Connexion' }) });
  await expect(form).toHaveCSS('padding-top', '40px'); // py-10
  await expect(form).toHaveCSS('background-color', 'rgb(255, 255, 255)'); // bg-surface
  await expect(page.locator('.intro')).toHaveCSS('background-color', 'rgb(194, 65, 12)'); // orange de la marque
  // La case « Afficher le mot de passe » est dessinée par l'appli : orange une fois cochée.
  const show = page.getByLabel('Afficher le mot de passe');
  await show.check();
  await expect(show).toHaveCSS('background-color', 'rgb(194, 65, 12)');
  await expect(page.locator('link[rel="stylesheet"]').first()).not.toHaveAttribute('media', 'print');
});

// Mode sombre : light-dark() dans le vrai CSS, et theme.js (choix gardé) appliqué avant l'affichage.
test('la connexion suit le mode sombre de l’ordinateur, sauf si on a choisi « Clair »', async ({ page }) => {
  await page.emulateMedia({ colorScheme: 'dark' });
  await page.goto('/login');
  await expect(page.locator('html')).toHaveCSS('background-color', 'rgb(17, 21, 27)');
  await page.evaluate(() => localStorage.setItem('ll-theme', 'light'));
  await page.reload();
  await expect(page.locator('html')).toHaveCSS('background-color', 'rgb(238, 241, 245)');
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
