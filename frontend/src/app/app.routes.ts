import { Routes } from '@angular/router';

// Une adresse par module. loadComponent ne charge le code d'une page que quand on l'ouvre.
export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'products' },
  { path: 'products', title: 'Produits', loadComponent: () => import('./products/products').then((m) => m.Products) },
  { path: 'contacts', title: 'Contacts', loadComponent: () => import('./contacts/contacts').then((m) => m.Contacts) },
  { path: '**', redirectTo: 'products' },
];
