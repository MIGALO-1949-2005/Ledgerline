import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, input, numberAttribute, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { NEXT_STEP, Quote, STATUS_LABEL, SalesService } from './sales.service';

const STEPS = ['BROUILLON', 'ENVOYE', 'ACCEPTE', 'COMMANDE'] as const;

@Component({
  selector: 'app-quote-detail',
  imports: [DatePipe, RouterLink],
  templateUrl: './quote-detail.html',
  styleUrl: './sales.css',
})
export class QuoteDetail {
  private readonly sales = inject(SalesService);

  // L'id vient de l'adresse /quotes/:id (withComponentInputBinding dans app.config.ts).
  readonly id = input.required({ transform: numberAttribute });

  protected readonly canEdit = inject(AuthService).hasRole('ADMIN', 'COMMERCIAL');
  protected readonly statusLabel = STATUS_LABEL;
  protected readonly steps = STEPS;
  protected readonly quote = signal<Quote | null>(null);
  protected readonly error = signal('');
  protected readonly busy = signal(false);
  protected readonly next = computed(() => {
    const q = this.quote();
    return q ? NEXT_STEP[q.status] : undefined;
  });
  protected readonly stepIndex = computed(() => STEPS.indexOf(this.quote()?.status ?? 'BROUILLON'));

  ngOnInit() {
    this.sales.quote(this.id()).subscribe({
      next: (q) => this.quote.set(q),
      error: (e: HttpErrorResponse) => this.error.set(e.status === 404 ? 'Devis introuvable.' : 'Impossible de charger le devis.'),
    });
  }

  protected advance() {
    const step = this.next();
    if (!step || this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    this.sales.advance(this.id(), step.action).subscribe({
      next: (q) => {
        this.quote.set(q);
        this.busy.set(false);
      },
      // 409 = le serveur refuse le changement d'état (ex. quelqu'un l'a déjà fait dans un autre onglet).
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        this.error.set(e.error?.message ?? 'Action refusée par le serveur.');
      },
    });
  }

  protected downloadPdf() {
    const q = this.quote();
    if (!q) return;
    this.sales.pdf(q.id).subscribe({
      next: (blob) => {
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = `${q.number}.pdf`;
        a.click();
        URL.revokeObjectURL(url);
      },
      error: () => this.error.set('Impossible de télécharger le PDF.'),
    });
  }
}
