import { DatePipe, formatDate } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, input, numberAttribute, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { NEXT_STEP, Purchase, PurchasingService, STATUS_LABEL } from './purchasing.service';

const STEPS = ['BROUILLON', 'ENVOYEE', 'RECUE'] as const;

@Component({
  selector: 'app-purchase-detail',
  imports: [DatePipe, ReactiveFormsModule, RouterLink],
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

  // La facture que le fournisseur nous envoie : son numéro, sa date, et l'échéance (facultative : 60 jours par défaut).
  protected readonly maxDate = formatDate(new Date(), 'yyyy-MM-dd', 'en');
  protected readonly invoiceForm = inject(NonNullableFormBuilder).group({
    supplierRef: ['', [Validators.required, Validators.maxLength(50)]],
    issuedOn: [this.maxDate, Validators.required],
    dueOn: [''],
  });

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

  protected registerInvoice() {
    if (this.busy()) return;
    if (this.invoiceForm.invalid) {
      this.error.set('Le numéro de facture du fournisseur et la date sont obligatoires.');
      return;
    }
    const v = this.invoiceForm.getRawValue();
    this.busy.set(true);
    this.error.set('');
    this.saved.set('');
    this.purchasing.registerInvoice(this.id(), { supplierRef: v.supplierRef.trim(), issuedOn: v.issuedOn, dueOn: v.dueOn || null }).subscribe({
      next: (invoice) => {
        this.busy.set(false);
        this.purchase.update((p) => (p ? { ...p, supplierInvoice: invoice } : p));
        this.saved.set(`Facture ${invoice.supplierRef} enregistrée (${invoice.number}), à payer avant le ${formatDate(invoice.dueOn, 'dd/MM/yyyy', 'en')}.`);
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        const err = e.error ?? {};
        this.error.set(err.message ?? err.supplierRef ?? err.issuedOn ?? 'Facture refusée par le serveur.');
      },
    });
  }
}
