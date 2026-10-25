import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { InvoiceSummary, InvoicingService, STATUS_LABEL } from './invoicing.service';

@Component({
  selector: 'app-invoices',
  imports: [DatePipe, RouterLink],
  templateUrl: './invoices.html',
  styleUrl: './invoicing.css',
})
export class Invoices {
  protected readonly statusLabel = STATUS_LABEL;
  protected readonly invoices = signal<InvoiceSummary[]>([]);
  protected readonly onlyToCollect = signal(false);
  protected readonly shown = computed(() =>
    this.onlyToCollect() ? this.invoices().filter((i) => i.status !== 'PAYEE') : this.invoices(),
  );
  protected readonly overdueCount = computed(() => this.invoices().filter((i) => i.overdue).length);
  protected readonly error = signal('');

  constructor() {
    inject(InvoicingService)
      .invoices()
      .subscribe({
        next: (list) => this.invoices.set(list),
        error: () => this.error.set('Impossible de charger les factures.'),
      });
  }

  protected toggle(event: Event) {
    this.onlyToCollect.set((event.target as HTMLInputElement).checked);
  }
}
