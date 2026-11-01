import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { PurchasingService, SUPPLIER_STATUS_LABEL, SupplierLedger } from './purchasing.service';
import { EmptyState } from '../empty';
import { Skeleton } from '../skeleton';

// L'échéancier fournisseurs : ce qu'il faut payer, la plus proche échéance en haut.
// Les totaux viennent du serveur : l'écran n'additionne jamais d'argent.
@Component({
  selector: 'app-supplier-invoices',
  imports: [EmptyState, Skeleton, DatePipe, RouterLink],
  templateUrl: './supplier-invoices.html',
  styleUrl: '../sales/sales.css',
})
export class SupplierInvoices {
  protected readonly statusLabel = SUPPLIER_STATUS_LABEL;
  protected readonly ledger = signal<SupplierLedger | null>(null);
  // Par défaut, seulement ce qui reste à payer : c'est la liste de travail.
  protected readonly onlyToPay = signal(true);
  protected readonly shown = computed(() => {
    const invoices = this.ledger()?.invoices ?? [];
    return this.onlyToPay() ? invoices.filter((f) => f.status !== 'PAYEE') : invoices;
  });
  protected readonly error = signal('');

  constructor() {
    inject(PurchasingService)
      .supplierInvoices()
      .subscribe({
        next: (ledger) => this.ledger.set(ledger),
        error: () => this.error.set('Impossible de charger les factures fournisseurs.'),
      });
  }

  protected toggle(event: Event) {
    this.onlyToPay.set((event.target as HTMLInputElement).checked);
  }
}
