import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';

export type InvoiceStatus = 'NON_PAYEE' | 'PARTIELLE' | 'PAYEE' | 'ANNULEE';
export type PaymentMethod = 'VIREMENT' | 'CHEQUE' | 'ESPECES' | 'CARTE';

// Montants en texte, calculés et figés par le serveur : l'écran les affiche sans jamais les recalculer.
export interface InvoiceSummary {
  id: number;
  number: string;
  orderId: number;
  orderNumber: string;
  partnerName: string;
  issuedOn: string;
  dueOn: string;
  totalInclVat: string;
  paid: string;
  remaining: string;
  status: InvoiceStatus;
  overdue: boolean;
}

export interface Invoice {
  summary: InvoiceSummary;
  lines: {
    position: number;
    reference: string;
    name: string;
    unit: string;
    quantity: string;
    unitPrice: string;
    vatRate: string;
    totalExclVat: string;
  }[];
  vatByRate: { rate: string; base: string; vat: string }[];
  totalExclVat: string;
  totalVat: string;
  payments: { id: number; amount: string; paidOn: string; method: PaymentMethod; reference: string | null }[];
  creditNote: CreditNote | null; // l'avoir qui annule la facture, s'il existe
  reminders: Reminder[]; // relances déjà envoyées, niveau 1 → 3
}

export interface CreditNote {
  number: string;
  issuedOn: string;
  reason: string;
  totalInclVat: string;
}

export interface Reminder {
  level: number;
  title: string;
  sentOn: string;
}

// Une facture en retard, pour la page « À relancer ».
export interface OverdueInvoice {
  invoiceId: number;
  number: string;
  partnerName: string;
  dueOn: string;
  daysLate: number;
  remaining: string;
  lastReminder: Reminder | null;
  nextReminder: string | null; // null : mise en demeure déjà envoyée
}

export interface NewPayment {
  amount: string;
  paidOn: string;
  method: PaymentMethod;
  reference: string;
}

export const STATUS_LABEL: Record<InvoiceStatus, string> = {
  NON_PAYEE: 'Non payée',
  PARTIELLE: 'Partiellement payée',
  PAYEE: 'Payée',
  ANNULEE: 'Annulée (avoir)',
};

export const METHOD_LABEL: Record<PaymentMethod, string> = {
  VIREMENT: 'Virement',
  CHEQUE: 'Chèque',
  ESPECES: 'Espèces',
  CARTE: 'Carte',
};

@Injectable({ providedIn: 'root' })
export class InvoicingService {
  private readonly http = inject(HttpClient);

  invoices() {
    return this.http.get<InvoiceSummary[]>('/api/invoices');
  }

  invoice(id: number) {
    return this.http.get<Invoice>(`/api/invoices/${id}`);
  }

  pdf(id: number) {
    return this.http.get(`/api/invoices/${id}/pdf`, { responseType: 'blob' });
  }

  invoiceOrder(orderId: number) {
    return this.http.post<Invoice>(`/api/orders/${orderId}/invoice`, null);
  }

  pay(invoiceId: number, payment: NewPayment) {
    return this.http.post<Invoice>(`/api/invoices/${invoiceId}/payments`, payment);
  }

  // Annuler = émettre un avoir. La facture n'est jamais effacée.
  cancel(invoiceId: number, reason: string) {
    return this.http.post<Invoice>(`/api/invoices/${invoiceId}/credit-note`, { reason });
  }

  creditNotePdf(invoiceId: number) {
    return this.http.get(`/api/invoices/${invoiceId}/credit-note/pdf`, { responseType: 'blob' });
  }

  overdue() {
    return this.http.get<OverdueInvoice[]>('/api/reminders');
  }

  // Enregistre la relance du niveau suivant ; sa lettre se télécharge ensuite avec reminderPdf().
  remind(invoiceId: number) {
    return this.http.post<Invoice>(`/api/invoices/${invoiceId}/reminders`, null);
  }

  reminderPdf(invoiceId: number, level: number) {
    return this.http.get(`/api/invoices/${invoiceId}/reminders/${level}/pdf`, { responseType: 'blob' });
  }
}
