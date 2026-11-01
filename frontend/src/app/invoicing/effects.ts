import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { EFFECT_LABEL, Effect, EffectStatus, InvoicingService, METHOD_LABEL, Portfolio } from './invoicing.service';

type Action = 'deposit' | 'clear' | 'bounce';
import { EmptyState } from '../empty';
import { Skeleton } from '../skeleton';

const DONE: Record<Action, string> = {
  deposit: 'remis à la banque',
  clear: 'encaissé',
  bounce: 'déclaré impayé : la facture redevient à encaisser',
};

// L'échéancier des chèques et LCN : la plus proche échéance en haut, et seulement les actions permises par l'état.
@Component({
  selector: 'app-effects',
  imports: [Skeleton, EmptyState, DatePipe, RouterLink],
  templateUrl: './effects.html',
  styleUrl: './invoicing.css',
})
export class Effects {
  private readonly invoicing = inject(InvoicingService);

  protected readonly canAct = inject(AuthService).hasRole('ADMIN', 'COMMERCIAL');
  protected readonly effectLabel = EFFECT_LABEL;
  protected readonly methodLabel = METHOD_LABEL;
  protected readonly statuses = Object.keys(EFFECT_LABEL) as EffectStatus[];

  protected readonly filter = signal<EffectStatus | ''>('');
  protected readonly portfolio = signal<Portfolio | null>(null);
  protected readonly busy = signal<number | null>(null);
  // Un impayé est définitif (écriture comptable, facture rouverte) : il faut cliquer une 2e fois pour confirmer.
  protected readonly confirmingBounce = signal<number | null>(null);
  protected readonly error = signal('');
  protected readonly saved = signal('');

  constructor() {
    this.load();
  }

  private load() {
    this.invoicing.effects(this.filter()).subscribe({
      next: (p) => this.portfolio.set(p),
      error: () => this.error.set('Impossible de charger les chèques et LCN.'),
    });
  }

  protected setFilter(event: Event) {
    this.filter.set((event.target as HTMLSelectElement).value as EffectStatus | '');
    this.load();
  }

  protected act(effect: Effect, action: Action) {
    if (this.busy()) return;
    this.busy.set(effect.paymentId);
    this.confirmingBounce.set(null);
    this.error.set('');
    this.saved.set('');
    this.invoicing.effectAction(effect.paymentId, action).subscribe({
      next: () => {
        this.busy.set(null);
        this.saved.set(`${this.methodLabel[effect.method]} ${effect.reference ?? ''} de ${effect.amount} (${effect.invoiceNumber}) ${DONE[action]}.`);
        this.load();
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(null);
        this.error.set(e.error?.message ?? 'Action refusée par le serveur.');
      },
    });
  }
}
