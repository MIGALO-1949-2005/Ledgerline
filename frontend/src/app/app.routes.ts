import { inject } from '@angular/core';
import { Routes } from '@angular/router';
import { authGuard, homeFor, roleGuard } from './auth/auth.guard';
import { AuthService } from './auth/auth.service';

// Une adresse par module. loadComponent ne charge le code d'une page que quand on l'ouvre.
export const routes: Routes = [
  { path: 'login', title: 'Connexion', loadComponent: () => import('./auth/login').then((m) => m.Login) },
  {
    path: '',
    canActivateChild: [authGuard],
    children: [
      { path: '', pathMatch: 'full', redirectTo: () => homeFor(inject(AuthService)) },
      {
        path: 'dashboard',
        title: 'Tableau de bord',
        canActivate: [roleGuard('ADMIN', 'COMMERCIAL')],
        loadComponent: () => import('./dashboard/dashboard').then((m) => m.Dashboard),
      },
      {
        path: 'users',
        title: 'Utilisateurs',
        canActivate: [roleGuard('ADMIN')],
        loadComponent: () => import('./users/users').then((m) => m.Users),
      },
      {
        path: 'audit',
        title: 'Journal',
        canActivate: [roleGuard('ADMIN')],
        loadComponent: () => import('./audit/audit').then((m) => m.Audit),
      },
      {
        path: 'vat',
        title: 'TVA',
        canActivate: [roleGuard('ADMIN')],
        loadComponent: () => import('./vat/vat').then((m) => m.Vat),
      },
      {
        path: 'fixed-assets',
        title: 'Immobilisations',
        canActivate: [roleGuard('ADMIN')],
        loadComponent: () => import('./assets/assets').then((m) => m.Assets),
      },
      {
        path: 'accounting',
        title: 'Comptabilité',
        canActivate: [roleGuard('ADMIN')],
        loadComponent: () => import('./accounting/accounting').then((m) => m.Accounting),
      },
      {
        path: 'aged-balance',
        title: 'Balance âgée',
        canActivate: [roleGuard('ADMIN')],
        loadComponent: () => import('./accounting/aged-balance').then((m) => m.AgedBalancePage),
      },
      {
        path: 'bank',
        title: 'Banque',
        canActivate: [roleGuard('ADMIN')],
        loadComponent: () => import('./bank/bank').then((m) => m.Bank),
      },
      {
        path: 'emails',
        title: 'E-mails',
        canActivate: [roleGuard('ADMIN')],
        loadComponent: () => import('./mail/emails').then((m) => m.Emails),
      },
      {
        path: 'payroll',
        title: 'Paie',
        canActivate: [roleGuard('ADMIN')],
        loadComponent: () => import('./payroll/payroll').then((m) => m.PayrollPage),
      },
      { path: 'account', title: 'Mon compte', loadComponent: () => import('./account/account').then((m) => m.Account) },
      { path: 'products', title: 'Produits', loadComponent: () => import('./products/products').then((m) => m.Products) },
      { path: 'contacts', title: 'Contacts', loadComponent: () => import('./contacts/contacts').then((m) => m.Contacts) },
      // Ventes facturées : pas pour le magasinier (même règle que SecurityConfig côté serveur).
      {
        path: '',
        canActivateChild: [roleGuard('ADMIN', 'COMMERCIAL')],
        children: [
          { path: 'quotes', title: 'Devis', loadComponent: () => import('./sales/quotes').then((m) => m.Quotes) },
          { path: 'quotes/:id', title: 'Devis', loadComponent: () => import('./sales/quote-detail').then((m) => m.QuoteDetail) },
          { path: 'invoices', title: 'Factures', loadComponent: () => import('./invoicing/invoices').then((m) => m.Invoices) },
          { path: 'reminders', title: 'À relancer', loadComponent: () => import('./invoicing/reminders').then((m) => m.Reminders) },
          { path: 'effects', title: 'Chèques et LCN', loadComponent: () => import('./invoicing/effects').then((m) => m.Effects) },
          {
            path: 'invoices/:id',
            title: 'Facture',
            loadComponent: () => import('./invoicing/invoice-detail').then((m) => m.InvoiceDetail),
          },
        ],
      },
      // Achats et fabrication : pas pour le commercial.
      {
        path: '',
        canActivateChild: [roleGuard('ADMIN', 'MAGASINIER')],
        children: [
          { path: 'purchases', title: 'Achats', loadComponent: () => import('./purchasing/purchases').then((m) => m.Purchases) },
          {
            path: 'supplier-invoices',
            title: 'Factures fournisseurs',
            loadComponent: () => import('./purchasing/supplier-invoices').then((m) => m.SupplierInvoices),
          },
          {
            path: 'purchases/:id',
            title: 'Achat',
            loadComponent: () => import('./purchasing/purchase-detail').then((m) => m.PurchaseDetail),
          },
          {
            path: 'manufacturing',
            title: 'Fabrication',
            loadComponent: () => import('./manufacturing/manufacturing').then((m) => m.Manufacturing),
          },
        ],
      },
      { path: 'stock', title: 'Stock', loadComponent: () => import('./stock/stock').then((m) => m.Stock) },
      {
        path: 'inventory',
        title: 'Inventaire',
        canActivate: [roleGuard('ADMIN', 'MAGASINIER')],
        loadComponent: () => import('./stock/inventory').then((m) => m.InventoryPage),
      },
      { path: 'orders', title: 'Commandes', loadComponent: () => import('./sales/orders').then((m) => m.Orders) },
      {
        path: 'orders/:id/deliveries',
        title: 'Livraisons',
        loadComponent: () => import('./sales/deliveries').then((m) => m.DeliveriesPage),
      },
    ],
  },
  { path: '**', redirectTo: '' },
];
