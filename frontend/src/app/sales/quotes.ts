import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { QuoteForm } from './quote-form';
import { NewQuote, Quote, STATUS_LABEL, SalesService } from './sales.service';
import { EmptyState } from '../empty';
import { Skeleton } from '../skeleton';

@Component({
  selector: 'app-quotes',
  imports: [Skeleton, EmptyState, QuoteForm, RouterLink],
  templateUrl: './quotes.html',
  styleUrl: './sales.css',
})
export class Quotes {
  private readonly sales = inject(SalesService);
  private readonly router = inject(Router);

  protected readonly canEdit = inject(AuthService).hasRole('ADMIN', 'COMMERCIAL');
  protected readonly statusLabel = STATUS_LABEL;
  protected readonly quotes = signal<Quote[] | null>(null);
  protected readonly error = signal('');

  constructor() {
    this.sales.quotes().subscribe({
      next: (list) => this.quotes.set(list),
      error: () => this.error.set('Impossible de charger les devis.'),
    });
  }

  protected create(quote: NewQuote) {
    this.error.set('');
    this.sales.create(quote).subscribe({
      next: (created) => this.router.navigate(['/quotes', created.id]),
      error: (e: HttpErrorResponse) => this.error.set(e.error?.message ?? 'Devis refusé par le serveur.'),
    });
  }
}
