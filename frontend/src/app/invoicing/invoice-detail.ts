import { DatePipe, formatDate } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, input, numberAttribute, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { saveFile } from '../download';
import { Invoice, InvoicingService, METHOD_LABEL, PaymentMethod, STATUS_LABEL } from './invoicing.service';

const AMOUNT = /^\d+(\.\d{1,2})?$/;

function today(): string {
  return formatDate(new Date(), 'yyyy-MM-dd', 'en');
}

@Component({
  selector: 'app-invoice-detail',
  imports: [DatePipe, ReactiveFormsModule, RouterLink],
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

  protected readonly form = inject(NonNullableFormBuilder).group({
    amount: ['', [Validators.required, Validators.pattern(AMOUNT), Validators.min(0.01)]],
    paidOn: [today(), Validators.required],
    method: ['VIREMENT' as PaymentMethod],
    reference: ['', Validators.maxLength(100)],
  });

  ngOnInit() {
    this.invoicing.invoice(this.id()).subscribe({
      next: (invoice) => this.show(invoice),
      error: (e: HttpErrorResponse) => this.error.set(e.status === 404 ? 'Facture introuvable.' : 'Impossible de charger la facture.'),
    });
  }

  // Propose par défaut le reste dû : le cas le plus courant est « le client paie tout ».
  private show(invoice: Invoice) {
    this.invoice.set(invoice);
    this.form.reset({ amount: invoice.summary.remaining, paidOn: today(), method: 'VIREMENT', reference: '' });
  }

  protected pay() {
    if (this.busy()) return;
    if (this.form.invalid) {
      this.error.set('Montant positif (2 décimales max), date et mode de paiement obligatoires.');
      return;
    }
    this.busy.set(true);
    this.error.set('');
    this.saved.set('');
    this.invoicing.pay(this.id(), this.form.getRawValue()).subscribe({
      next: (invoice) => {
        this.busy.set(false);
        this.saved.set('Paiement enregistré.');
        this.show(invoice);
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        const err = e.error ?? {};
        this.error.set(err.message ?? err.amount ?? err.paidOn ?? err.method ?? 'Paiement refusé par le serveur.');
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
}
