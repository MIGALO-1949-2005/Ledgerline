import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { InvoicingService } from '../invoicing/invoicing.service';
import { DELIVERY_LABEL, Order, SalesService } from './sales.service';
import { EmptyState } from '../empty';
import { Skeleton } from '../skeleton';

@Component({
  selector: 'app-orders',
  imports: [Skeleton, EmptyState, DatePipe, RouterLink],
  templateUrl: './orders.html',
  styleUrl: './sales.css',
})
export class Orders {
  private readonly invoicing = inject(InvoicingService);
  private readonly router = inject(Router);

  protected readonly canBill = inject(AuthService).hasRole('ADMIN', 'COMMERCIAL');
  protected readonly deliveryLabel = DELIVERY_LABEL;
  protected readonly orders = signal<Order[] | null>(null);
  protected readonly error = signal('');
  protected readonly busy = signal<number | null>(null);

  constructor() {
    inject(SalesService)
      .orders()
      .subscribe({
        next: (list) => this.orders.set(list),
        error: () => this.error.set('Impossible de charger les commandes.'),
      });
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
