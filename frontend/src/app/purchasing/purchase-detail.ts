import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, input, numberAttribute, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { NEXT_STEP, Purchase, PurchasingService, STATUS_LABEL } from './purchasing.service';

const STEPS = ['BROUILLON', 'ENVOYEE', 'RECUE'] as const;

@Component({
  selector: 'app-purchase-detail',
  imports: [DatePipe, RouterLink],
  templateUrl: './purchase-detail.html',
  styleUrl: '../sales/sales.css',
})
export class PurchaseDetail {
  private readonly purchasing = inject(PurchasingService);

  readonly id = input.required({ transform: numberAttribute });

  protected readonly canEdit = inject(AuthService).hasRole('ADMIN', 'MAGASINIER');
  protected readonly statusLabel = STATUS_LABEL;
  protected readonly steps = STEPS;
  protected readonly purchase = signal<Purchase | null>(null);
  protected readonly error = signal('');
  protected readonly saved = signal('');
  protected readonly busy = signal(false);
  protected readonly next = computed(() => {
    const p = this.purchase();
    return p ? NEXT_STEP[p.status] : undefined;
  });
  protected readonly stepIndex = computed(() => STEPS.indexOf(this.purchase()?.status ?? 'BROUILLON'));

  ngOnInit() {
    this.purchasing.purchase(this.id()).subscribe({
      next: (p) => this.purchase.set(p),
      error: (e: HttpErrorResponse) => this.error.set(e.status === 404 ? 'Achat introuvable.' : "Impossible de charger l'achat."),
    });
  }

  protected advance() {
    const step = this.next();
    if (!step || this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    this.saved.set('');
    this.purchasing.advance(this.id(), step.action).subscribe({
      next: (p) => {
        this.purchase.set(p);
        this.busy.set(false);
        if (p.status === 'RECUE') this.saved.set('Réception enregistrée : le stock a été augmenté.');
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        this.error.set(e.error?.message ?? 'Action refusée par le serveur.');
      },
    });
  }
}
