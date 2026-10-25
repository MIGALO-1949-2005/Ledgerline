import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { InvoiceSummary, InvoicingService } from '../invoicing/invoicing.service';
import { Order, SalesService } from './sales.service';

@Component({
  selector: 'app-orders',
  imports: [DatePipe, RouterLink],
  templateUrl: './orders.html',
  styleUrl: './sales.css',
})
export class Orders {
  private readonly invoicing = inject(InvoicingService);
  private readonly router = inject(Router);

  protected readonly canBill = inject(AuthService).hasRole('ADMIN', 'COMMERCIAL');
  protected readonly orders = signal<Order[]>([]);
  private readonly invoices = signal<InvoiceSummary[]>([]);
  // Pour chaque commande, sa facture (si elle existe) : un Map se lit en une ligne dans le HTML.
  protected readonly invoiceOf = computed(() => new Map(this.invoices().map((i) => [i.orderId, i])));
  protected readonly error = signal('');
  protected readonly busy = signal<number | null>(null);

  constructor() {
    inject(SalesService)
      .orders()
      .subscribe({
        next: (list) => this.orders.set(list),
        error: () => this.error.set('Impossible de charger les commandes.'),
      });
    this.invoicing.invoices().subscribe((list) => this.invoices.set(list));
  }

  protected bill(order: Order) {
    if (this.busy()) return;
    this.busy.set(order.id);
    this.error.set('');
    this.invoicing.invoiceOrder(order.id).subscribe({
      next: (invoice) => this.router.navigate(['/invoices', invoice.summary.id]),
      error: (e: HttpErrorResponse) => {
        this.busy.set(null);
        this.error.set(e.error?.message ?? 'Facturation refusée par le serveur.');
      },
    });
  }
}
