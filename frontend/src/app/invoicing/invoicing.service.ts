import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Page } from '../pager';

export type InvoiceStatus = 'NON_PAYEE' | 'PARTIELLE' | 'PAYEE' | 'ANNULEE';
export type PaymentMethod = 'VIREMENT' | 'CHEQUE' | 'ESPECES' | 'CARTE' | 'LCN';
// Cycle de vie d'un chèque ou d'une LCN ; null pour un paiement direct (virement, espèces, carte).
export type EffectStatus = 'EN_PORTEFEUILLE' | 'REMIS' | 'ENCAISSE' | 'IMPAYE';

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
  partnerIce: string | null; // ICE du client copié le jour de la facture (null = pas d'ICE)
  deliveryRefs: string | null; // BL facturés (« BL-00001, BL-00002 ») ; null = toute la commande
  totalInWords: string; // le TTC en toutes lettres, écrit par le serveur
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
  payments: Payment[];
  creditNote: CreditNote | null; // l'avoir qui annule la facture, s'il existe
  reminders: Reminder[]; // relances déjà envoyées, niveau 1 → 3
}

export interface Payment {
  id: number;
  amount: string;
  paidOn: string;
  method: PaymentMethod;
  reference: string | null;
  effectStatus: EffectStatus | null;
  dueOn: string | null;
  settledOn: string | null;
}

// Une ligne du portefeuille (EffectService.EffectResponse). due = échéance arrivée, effet pas encore réglé.
export interface Effect {
  paymentId: number;
  invoiceId: number;
  invoiceNumber: string;
  partnerName: string;
  method: PaymentMethod;
  reference: string | null;
  amount: string;
  receivedOn: string;
  dueOn: string;
  status: EffectStatus;
  settledOn: string | null;
  due: boolean;
}

export interface Portfolio {
  effects: Effect[];
  inHand: string;
  deposited: string;
  bounced: string;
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
  dueOn: string | null; // échéance d'un chèque ou d'une LCN (obligatoire pour une LCN)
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
  LCN: 'LCN (effet)',
};

export const EFFECT_LABEL: Record<EffectStatus, string> = {
  EN_PORTEFEUILLE: 'En portefeuille',
  REMIS: 'Remis à la banque',
  ENCAISSE: 'Encaissé',
  IMPAYE: 'Impayé',
};

// Ce que l'écran demande au serveur. « TO_COLLECT » = non payées + partielles (deux statuts à la fois).
export type InvoiceSort = 'number' | 'partnerName' | 'issuedOn' | 'dueOn' | 'totalInclVat';
export interface InvoiceQuery {
  q: string;
  status: InvoiceStatus | 'TO_COLLECT' | '';
  from: string;
  to: string;
  sort: InvoiceSort;
  dir: 'asc' | 'desc';
  page: number;
}

// Les filtres vides ne partent pas : /api/invoices?status=NON_PAYEE&status=PARTIELLE&sort=dueOn&dir=asc&page=0
function filterParams(query: InvoiceQuery) {
  let params = new HttpParams().set('sort', query.sort).set('dir', query.dir);
  if (query.q.trim()) params = params.set('q', query.q.trim());
  const statuses = query.status === 'TO_COLLECT' ? ['NON_PAYEE', 'PARTIELLE'] : query.status ? [query.status] : [];
  for (const s of statuses) params = params.append('status', s);
  if (query.from) params = params.set('from', query.from);
  if (query.to) params = params.set('to', query.to);
  return params;
}

@Injectable({ providedIn: 'root' })
export class InvoicingService {
  private readonly http = inject(HttpClient);

  invoices(query: InvoiceQuery) {
    const params = filterParams(query).set('page', query.page).set('size', 20);
    return this.http.get<Page<InvoiceSummary>>('/api/invoices', { params });
  }

  // Toutes les lignes qui correspondent aux filtres (pas seulement la page affichée), en CSV pour Excel.
  exportCsv(query: InvoiceQuery) {
    return this.http.get('/api/invoices/export', { params: filterParams(query), responseType: 'blob' });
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

  // Le portefeuille de chèques et de LCN, la plus proche échéance d'abord.
  effects(status: EffectStatus | '') {
    return this.http.get<Portfolio>('/api/effects', { params: status ? { status } : {} });
  }

  // deposit = remettre à la banque ; clear = encaissé ; bounce = impayé (date du jour côté serveur).
  effectAction(paymentId: number, action: 'deposit' | 'clear' | 'bounce') {
    return this.http.post<Effect>(`/api/effects/${paymentId}/${action}`, null);
  }
}
