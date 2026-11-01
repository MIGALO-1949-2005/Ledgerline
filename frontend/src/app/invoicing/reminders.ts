import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { saveFile } from '../download';
import { InvoicingService, OverdueInvoice } from './invoicing.service';
import { EmptyState } from '../empty';
import { Skeleton } from '../skeleton';

// La liste de travail du recouvrement : toutes les factures en retard, la plus ancienne échéance en haut.
@Component({
  selector: 'app-reminders',
  imports: [Skeleton, EmptyState, DatePipe, RouterLink],
  templateUrl: './reminders.html',
  styleUrl: './invoicing.css',
})
export class Reminders {
  private readonly invoicing = inject(InvoicingService);

  protected readonly canRemind = inject(AuthService).hasRole('ADMIN', 'COMMERCIAL');
  protected readonly overdue = signal<OverdueInvoice[] | null>(null);
  protected readonly busy = signal<number | null>(null);
  protected readonly error = signal('');
  protected readonly saved = signal('');

  constructor() {
    this.load();
  }

  private load() {
    this.invoicing.overdue().subscribe({
      next: (list) => this.overdue.set(list),
      error: () => this.error.set('Impossible de charger les factures en retard.'),
    });
  }

  // Enregistre la relance suivante, télécharge sa lettre, puis recharge la liste.
  protected remind(row: OverdueInvoice) {
    if (this.busy()) return;
    this.busy.set(row.invoiceId);
    this.error.set('');
    this.saved.set('');
    this.invoicing.remind(row.invoiceId).subscribe({
      next: (invoice) => {
        const last = invoice.reminders[invoice.reminders.length - 1];
        this.invoicing.reminderPdf(row.invoiceId, last.level).subscribe((blob) =>
          saveFile(blob, `relance-${last.level}-${row.number}.pdf`),
        );
        this.busy.set(null);
        this.saved.set(`${last.title} enregistré(e) pour ${row.number} (${row.partnerName}).`);
        this.load();
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(null);
        this.error.set(e.error?.message ?? 'Relance refusée par le serveur.');
      },
    });
  }
}
