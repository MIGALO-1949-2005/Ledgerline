import { DatePipe, formatDate } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, input, numberAttribute, signal } from '@angular/core';
import { DateField } from '../date-field/date-field';
import { toSignal } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { saveFile } from '../download';
import { SendEmail } from '../mail/send-email';
import { EFFECT_LABEL, Invoice, InvoicingService, METHOD_LABEL, PaymentMethod, STATUS_LABEL } from './invoicing.service';

const AMOUNT = /^\d+(\.\d{1,2})?$/;

function today(): string {
  return formatDate(new Date(), 'yyyy-MM-dd', 'en');
}

@Component({
  selector: 'app-invoice-detail',
  imports: [DateField, DatePipe, ReactiveFormsModule, RouterLink, SendEmail],
  templateUrl: './invoice-detail.html',
  styleUrl: './invoicing.css',
})
export class InvoiceDetail {
  private readonly invoicing = inject(InvoicingService);

  readonly id = input.required({ transform: numberAttribute });

  protected readonly canPay = inject(AuthService).hasRole('ADMIN', 'COMMERCIAL');
  protected readonly statusLabel = STATUS_LABEL;
  protected readonly methodLabel = METHOD_LABEL;
  protected readonly methods = Object.keys(METHOD_LABEL) as PaymentMethod[];
  protected readonly invoice = signal<Invoice | null>(null);
  protected readonly error = signal('');
  protected readonly saved = signal('');
  protected readonly busy = signal(false);
  protected readonly maxDate = today();

  // Annuler par un avoir est IRRÉVERSIBLE : on demande un motif, puis une confirmation explicite.
  protected readonly confirmingCancel = signal(false);
  protected readonly cancelReason = inject(NonNullableFormBuilder).control('', [Validators.required, Validators.maxLength(200)]);

  protected readonly form = inject(NonNullableFormBuilder).group({
    amount: ['', [Validators.required, Validators.pattern(AMOUNT), Validators.min(0.01)]],
    paidOn: [today(), Validators.required],
    method: ['VIREMENT' as PaymentMethod],
    reference: ['', Validators.maxLength(100)],
    dueOn: [''],
  });

  // L'échéance n'a de sens que pour un chèque ou une LCN.
  private readonly method = toSignal(this.form.controls.method.valueChanges, { initialValue: this.form.controls.method.value });
  protected readonly isEffect = computed(() => this.method() === 'CHEQUE' || this.method() === 'LCN');
  protected readonly effectLabel = EFFECT_LABEL;

  ngOnInit() {
    this.invoicing.invoice(this.id()).subscribe({
      next: (invoice) => this.show(invoice),
      error: (e: HttpErrorResponse) => this.error.set(e.status === 404 ? 'Facture introuvable.' : 'Impossible de charger la facture.'),
    });
  }

  // Propose par défaut le reste dû : le cas le plus courant est « le client paie tout ».
  private show(invoice: Invoice) {
    this.invoice.set(invoice);
    this.form.reset({ amount: invoice.summary.remaining, paidOn: today(), method: 'VIREMENT', reference: '', dueOn: '' });
  }

  protected pay() {
    if (this.busy()) return;
    if (this.form.invalid) {
      this.error.set('Montant positif (2 décimales max), date et mode de paiement obligatoires.');
      return;
    }
    const values = this.form.getRawValue();
    if (values.method === 'LCN' && !values.dueOn) {
      this.error.set("Une LCN a toujours une date d'échéance.");
      return;
    }
    this.busy.set(true);
    this.error.set('');
    this.saved.set('');
    // Pas d'échéance pour un paiement direct ; « vide » devient null pour le serveur.
    this.invoicing.pay(this.id(), { ...values, dueOn: this.isEffect() && values.dueOn ? values.dueOn : null }).subscribe({
      next: (invoice) => {
        this.busy.set(false);
        this.saved.set('Paiement enregistré.');
        this.show(invoice);
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        const err = e.error ?? {};
        this.error.set(err.message ?? err.amount ?? err.paidOn ?? err.method ?? err.dueOn ?? 'Paiement refusé par le serveur.');
      },
    });
  }

  protected downloadPdf() {
    const inv = this.invoice();
    if (!inv) return;
    this.invoicing.pdf(inv.summary.id).subscribe({
      next: (blob) => saveFile(blob, `${inv.summary.number}.pdf`),
      error: () => this.error.set('Impossible de télécharger le PDF.'),
    });
  }

  protected cancel() {
    if (this.busy() || this.cancelReason.invalid) {
      this.error.set("Indique le motif de l'avoir (200 caractères max).");
      return;
    }
    this.busy.set(true);
    this.error.set('');
    this.saved.set('');
    this.invoicing.cancel(this.id(), this.cancelReason.value.trim()).subscribe({
      next: (invoice) => {
        this.busy.set(false);
        this.confirmingCancel.set(false);
        this.saved.set(`Facture annulée par l'avoir ${invoice.creditNote?.number}.`);
        this.show(invoice);
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        this.error.set(e.error?.message ?? e.error?.reason ?? 'Avoir refusé par le serveur.');
      },
    });
  }

  protected downloadCreditNote() {
    const inv = this.invoice();
    if (!inv?.creditNote) return;
    this.invoicing.creditNotePdf(inv.summary.id).subscribe({
      next: (blob) => saveFile(blob, `${inv.creditNote!.number}.pdf`),
      error: () => this.error.set("Impossible de télécharger l'avoir."),
    });
  }

  // Enregistre la relance suivante, puis télécharge sa lettre.
  protected remind() {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    this.saved.set('');
    this.invoicing.remind(this.id()).subscribe({
      next: (invoice) => {
        this.busy.set(false);
        this.show(invoice);
        const last = invoice.reminders[invoice.reminders.length - 1];
        this.saved.set(`${last.title} enregistré(e) : la lettre se télécharge.`);
        this.downloadReminder(last.level);
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        this.error.set(e.error?.message ?? 'Relance refusée par le serveur.');
      },
    });
  }

  protected downloadReminder(level: number) {
    const inv = this.invoice();
    if (!inv) return;
    this.invoicing.reminderPdf(inv.summary.id, level).subscribe({
      next: (blob) => saveFile(blob, `relance-${level}-${inv.summary.number}.pdf`),
      error: () => this.error.set('Impossible de télécharger la lettre de relance.'),
    });
  }
}
