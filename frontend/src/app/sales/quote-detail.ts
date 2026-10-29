import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, input, numberAttribute, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { saveFile } from '../download';
import { QuoteForm } from './quote-form';
import { NEXT_STEP, NewQuote, Quote, STATUS_LABEL, SalesService } from './sales.service';
import { SendEmail } from '../mail/send-email';

const STEPS = ['BROUILLON', 'ENVOYE', 'ACCEPTE', 'COMMANDE'] as const;

@Component({
  selector: 'app-quote-detail',
  imports: [DatePipe, QuoteForm, RouterLink, SendEmail],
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
  protected readonly editing = signal(false);
  protected readonly saved = signal('');
  protected readonly next = computed(() => {
    const q = this.quote();
    return q ? NEXT_STEP[q.status] : undefined;
  });
  // Ce que le formulaire attend pour se préremplir. computed() : le même objet tant que le devis ne change pas.
  protected readonly asForm = computed<NewQuote | null>(() => {
    const q = this.quote();
    return q ? { partnerId: q.partnerId, lines: q.lines.map((l) => ({ productId: l.productId, quantity: l.quantity })) } : null;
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

  protected update(changes: NewQuote) {
    this.error.set('');
    this.saved.set('');
    this.sales.update(this.id(), changes).subscribe({
      next: (q) => {
        this.quote.set(q);
        this.editing.set(false);
        this.saved.set('Devis modifié. Les prix ont été repris des produits actuels.');
      },
      error: (e: HttpErrorResponse) => this.error.set(e.error?.message ?? 'Modification refusée par le serveur.'),
    });
  }

  protected downloadPdf() {
    const q = this.quote();
    if (!q) return;
    this.sales.pdf(q.id).subscribe({
      next: (blob) => saveFile(blob, `${q.number}.pdf`),
      error: () => this.error.set('Impossible de télécharger le PDF.'),
    });
  }
}
