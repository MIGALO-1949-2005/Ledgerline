import { DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { PurchasingService, SupplierInvoice } from './purchasing.service';

// Les factures reçues des fournisseurs, la plus proche échéance d'abord : ce qu'il faudra payer en premier.
// shortcut: pas encore de « reste à payer » ni de total : ils arrivent avec les paiements fournisseurs (12b).
@Component({
  selector: 'app-supplier-invoices',
  imports: [DatePipe, RouterLink],
  templateUrl: './supplier-invoices.html',
  styleUrl: '../sales/sales.css',
})
export class SupplierInvoices {
  protected readonly invoices = signal<SupplierInvoice[] | null>(null);
  protected readonly error = signal('');

  constructor() {
    inject(PurchasingService)
      .supplierInvoices()
      .subscribe({
        next: (list) => this.invoices.set(list),
        error: () => this.error.set('Impossible de charger les factures fournisseurs.'),
      });
  }
}
