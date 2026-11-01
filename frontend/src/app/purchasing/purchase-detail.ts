import { DatePipe, formatDate } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, input, numberAttribute, signal } from '@angular/core';
import { DateField } from '../date-field/date-field';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import {
  NEXT_STEP,
  Purchase,
  PurchasingService,
  STATUS_LABEL,
  SUPPLIER_METHOD_LABEL,
  SUPPLIER_STATUS_LABEL,
  SupplierInvoice,
  SupplierPaymentMethod,
  ReturnableLine,
} from './purchasing.service';

const STEPS = ['BROUILLON', 'ENVOYEE', 'RECUE'] as const;
const AMOUNT = /^\d+(\.\d{1,2})?$/;

@Component({
  selector: 'app-purchase-detail',
  imports: [DateField, DatePipe, ReactiveFormsModule, RouterLink],
  templateUrl: './purchase-detail.html',
  styleUrl: '../sales/sales.css',
})
export class PurchaseDetail {
  private readonly purchasing = inject(PurchasingService);

  readonly id = input.required({ transform: numberAttribute });

  protected readonly canEdit = inject(AuthService).hasRole('ADMIN', 'MAGASINIER');
  // Payer, c'est de l'argent qui sort : l'admin seulement.
  protected readonly canPay = inject(AuthService).hasRole('ADMIN');
  protected readonly supplierStatusLabel = SUPPLIER_STATUS_LABEL;
  protected readonly methodLabel = SUPPLIER_METHOD_LABEL;
  protected readonly methods = Object.keys(SUPPLIER_METHOD_LABEL) as SupplierPaymentMethod[];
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

  // Par défaut on propose de payer tout le reste : le cas le plus courant.
  protected readonly payForm = inject(NonNullableFormBuilder).group({
    amount: ['', [Validators.required, Validators.pattern(AMOUNT)]],
    paidOn: [this.maxDate, Validators.required],
    method: ['VIREMENT' as SupplierPaymentMethod],
    reference: ['', Validators.maxLength(100)],
  });

  ngOnInit() {
    this.purchasing.purchase(this.id()).subscribe({
      next: (p) => {
        this.purchase.set(p);
        if (p.supplierInvoice) this.resetPayForm(p.supplierInvoice);
      },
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
        this.resetPayForm(invoice);
        this.saved.set(`Facture ${invoice.supplierRef} enregistrée (${invoice.number}), à payer avant le ${formatDate(invoice.dueOn, 'dd/MM/yyyy', 'en')}.`);
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        const err = e.error ?? {};
        this.error.set(err.message ?? err.supplierRef ?? err.issuedOn ?? 'Facture refusée par le serveur.');
      },
    });
  }

  // Ce qui peut encore être retourné sur une ligne (reçu − déjà retourné), pour borner la saisie.
  protected left(line: ReturnableLine) {
    return Number(line.received) - Number(line.returned);
  }

  // Les cases vides ou à 0 ne partent pas ; le serveur contrôle les quantités et le reste à payer.
  protected createCreditNote(form: HTMLFormElement) {
    const invoice = this.purchase()?.supplierInvoice;
    if (!invoice || this.busy()) return;
    const value = (name: string) => (form.elements.namedItem(name) as HTMLInputElement | null)?.value.trim() ?? '';
    const lines = invoice.returnable
      .map((l) => ({ position: l.position, quantity: value(`qty-${l.position}`) }))
      .filter((l) => l.quantity !== '' && Number(l.quantity) > 0);
    if (!value('supplierRef') || !value('reason') || lines.length === 0) {
      this.error.set('N° de l’avoir, motif et au moins une quantité retournée sont obligatoires.');
      return;
    }
    this.busy.set(true);
    this.error.set('');
    this.saved.set('');
    this.purchasing
      .creditNote(invoice.id, { supplierRef: value('supplierRef'), issuedOn: value('issuedOn'), reason: value('reason'), lines })
      .subscribe({
        next: (updated) => {
          this.busy.set(false);
          this.purchase.update((p) => (p ? { ...p, supplierInvoice: updated } : p));
          this.resetPayForm(updated);
          form.reset();
          this.saved.set(`Avoir enregistré : il reste ${updated.remaining} à payer.`);
        },
        error: (e: HttpErrorResponse) => {
          this.busy.set(false);
          const err = e.error ?? {};
          this.error.set(err.message ?? err.supplierRef ?? err.reason ?? err.lines ?? 'Avoir refusé par le serveur.');
        },
      });
  }

  private resetPayForm(invoice: SupplierInvoice) {
    this.payForm.reset({ amount: invoice.remaining, paidOn: this.maxDate, method: 'VIREMENT', reference: '' });
  }

  protected paySupplier() {
    const invoice = this.purchase()?.supplierInvoice;
    if (!invoice || this.busy()) return;
    if (this.payForm.invalid) {
      this.error.set('Montant positif (2 décimales au plus) et date obligatoires.');
      return;
    }
    this.busy.set(true);
    this.error.set('');
    this.saved.set('');
    this.purchasing.paySupplier(invoice.id, this.payForm.getRawValue()).subscribe({
      next: (updated) => {
        this.busy.set(false);
        this.purchase.update((p) => (p ? { ...p, supplierInvoice: updated } : p));
        this.resetPayForm(updated);
        this.saved.set(updated.status === 'PAYEE' ? `Facture ${updated.supplierRef} entièrement payée.` : `Paiement enregistré : il reste ${updated.remaining} à payer.`);
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        const err = e.error ?? {};
        this.error.set(err.message ?? err.amount ?? err.paidOn ?? err.method ?? 'Paiement refusé par le serveur.');
      },
    });
  }
}
