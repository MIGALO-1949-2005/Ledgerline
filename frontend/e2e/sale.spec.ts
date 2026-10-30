import { expect, test } from '@playwright/test';
import { RUN, login } from './login';

// Le parcours principal de l'appli, comme un vrai utilisateur : client → produit → devis → commande → facture → paiement.
// Données d'exemple uniquement, avec un suffixe unique (RUN).
test('de nouveau client à facture payée', async ({ page }) => {
  const client = `Client E2E ${RUN}`;
  const reference = `E2E-${RUN}`;
  await login(page);

  // 1. Un client.
  await page.goto('/contacts');
  await page.getByLabel('Type').selectOption('CLIENT');
  await page.getByLabel('Nom', { exact: true }).fill(client);
  await page.getByRole('button', { name: 'Ajouter' }).click();
  await expect(page.getByRole('cell', { name: client, exact: true })).toBeVisible();

  // 2. Un produit à 100 HT, TVA 20 %.
  await page.goto('/products');
  await page.getByLabel('Référence').fill(reference);
  await page.getByLabel('Nom', { exact: true }).fill('Produit de test E2E');
  await page.getByLabel('Prix HT').fill('100.00');
  await page.getByLabel('TVA').selectOption('20');
  await page.getByRole('button', { name: 'Ajouter' }).click();
  await expect(page.getByRole('cell', { name: reference, exact: true })).toBeVisible();

  // 3. Un devis : 2 × 100 HT = 240 TTC. Les listes Angular ([ngValue]) ont des valeurs internes : on choisit par le texte.
  await page.goto('/quotes');
  await page.getByLabel('Client').selectOption({ label: client });
  const product = page.getByLabel('Produit');
  const option = product.locator('option', { hasText: reference });
  await product.selectOption((await option.getAttribute('value'))!);
  await page.getByLabel('Quantité').fill('2');
  await page.getByRole('button', { name: 'Créer le devis' }).click();
  await expect(page).toHaveURL(/\/quotes\/\d+/);
  await expect(page.getByText('240.00').first()).toBeVisible();

  // 4. Envoyé → accepté → commande.
  for (const step of ['Marquer comme envoyé', 'Marquer comme accepté', 'Transformer en commande']) {
    await page.getByRole('button', { name: step }).click();
    await expect(page.getByRole('button', { name: step })).toBeHidden();
  }

  // 5. La commande est facturée.
  await page.goto('/orders');
  const order = page.getByRole('row').filter({ hasText: client });
  await order.getByRole('button', { name: 'Facturer', exact: true }).click();
  await expect(page).toHaveURL(/\/invoices\/\d+/);
  const status = page.locator('.badge').first();
  await expect(status).toHaveText('Non payée');

  // 6. Paiement du total (le formulaire propose déjà le reste dû) : la facture est payée.
  await expect(page.getByLabel('Montant')).toHaveValue('240.00');
  await page.getByRole('button', { name: 'Enregistrer le paiement' }).click();
  await expect(status).toHaveText('Payée');
});
