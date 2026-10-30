import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';

export type PurchaseStatus = 'BROUILLON' | 'ENVOYEE' | 'RECUE';

// Montants et quantités en texte, calculés par le serveur : l'écran les affiche sans les recalculer.
export interface Purchase {
  id: number;
  number: string;
  supplierId: number;
  supplierName: string;
  status: PurchaseStatus;
  createdAt: string;
  receivedAt: string | null;
  lines: {
    position: number;
    productId: number;
    reference: string;
    name: string;
    unit: string;
    quantity: string;
    unitCost: string;
    vatRate: string;
    totalExclVat: string;
  }[];
  totalExclVat: string;
  totalVat: string;
  totalInclVat: string;
  supplierInvoice?: SupplierInvoice | null; // seulement dans le détail d'un achat
}

// La facture reçue du fournisseur (son numéro à lui) ; montants figés, copiés de l'achat.
export interface SupplierInvoice {
  id: number;
  number: string;
  supplierRef: string;
  supplierId: number;
  supplierName: string;
  purchaseId: number;
  purchaseNumber: string;
  issuedOn: string;
  dueOn: string;
  totalExclVat: string;
  totalVat: string;
  totalInclVat: string;
  paid: string;
  remaining: string;
  status: SupplierInvoiceStatus;
  overdue: boolean; // échéance dépassée et pas tout payé
  payments: SupplierPayment[];
  credited: string; // retiré par les avoirs du fournisseur (TTC)
  creditNotes: SupplierCreditNote[];
  returnable: ReturnableLine[]; // lignes de l'achat : reçu et déjà retourné
}

export interface SupplierCreditNote {
  id: number;
  number: string;
  supplierRef: string;
  issuedOn: string;
  reason: string;
  totalExclVat: string;
  totalVat: string;
  totalInclVat: string;
}

export interface ReturnableLine {
  position: number;
  reference: string;
  name: string;
  unitCost: string;
  received: string;
  returned: string;
}

export interface NewSupplierCreditNote {
  supplierRef: string;
  issuedOn: string;
  reason: string;
  lines: { position: number; quantity: string }[];
}

export type SupplierInvoiceStatus = 'NON_PAYEE' | 'PARTIELLE' | 'PAYEE';
export type SupplierPaymentMethod = 'VIREMENT' | 'CHEQUE' | 'ESPECES';

export const SUPPLIER_STATUS_LABEL: Record<SupplierInvoiceStatus, string> = {
  NON_PAYEE: 'Non payée',
  PARTIELLE: 'Payée en partie',
  PAYEE: 'Payée',
};

export const SUPPLIER_METHOD_LABEL: Record<SupplierPaymentMethod, string> = {
  VIREMENT: 'Virement',
  CHEQUE: 'Chèque',
  ESPECES: 'Espèces',
};

export interface SupplierPayment {
  id: number;
  amount: string;
  paidOn: string;
  method: SupplierPaymentMethod;
  reference: string | null;
}

export interface NewSupplierPayment {
  amount: string;
  paidOn: string;
  method: SupplierPaymentMethod;
  reference: string;
}

// L'échéancier : les factures (la plus proche échéance d'abord) et les totaux calculés par le serveur.
export interface SupplierLedger {
  invoices: SupplierInvoice[];
  totalToPay: string;
  overdueToPay: string;
}

// dueOn vide : le serveur met l'échéance légale par défaut (60 jours).
export interface NewSupplierInvoice {
  supplierRef: string;
  issuedOn: string;
  dueOn: string | null;
}

export interface NewPurchase {
  supplierId: number;
  lines: { productId: number; quantity: string; unitCost: string }[];
}

export const STATUS_LABEL: Record<PurchaseStatus, string> = {
  BROUILLON: 'Brouillon',
  ENVOYEE: 'Envoyée',
  RECUE: 'Reçue',
};

// L'action qui mène à l'état suivant, et son libellé.
export const NEXT_STEP: Partial<Record<PurchaseStatus, { action: 'send' | 'receive'; label: string }>> = {
  BROUILLON: { action: 'send', label: 'Marquer comme envoyée au fournisseur' },
  ENVOYEE: { action: 'receive', label: 'Réceptionner (entrée en stock)' },
};

@Injectable({ providedIn: 'root' })
export class PurchasingService {
  private readonly http = inject(HttpClient);

  purchases() {
    return this.http.get<Purchase[]>('/api/purchases');
  }

  purchase(id: number) {
    return this.http.get<Purchase>(`/api/purchases/${id}`);
  }

  create(purchase: NewPurchase) {
    return this.http.post<Purchase>('/api/purchases', purchase);
  }

  advance(id: number, action: 'send' | 'receive') {
    return this.http.post<Purchase>(`/api/purchases/${id}/${action}`, null);
  }

  // Avoir du fournisseur : des quantités retournées ; le stock sort, le reste à payer baisse.
  creditNote(supplierInvoiceId: number, note: NewSupplierCreditNote) {
    return this.http.post<SupplierInvoice>(`/api/supplier-invoices/${supplierInvoiceId}/credit-notes`, note);
  }

  registerInvoice(purchaseId: number, invoice: NewSupplierInvoice) {
    return this.http.post<SupplierInvoice>(`/api/purchases/${purchaseId}/supplier-invoice`, invoice);
  }

  // Toutes les factures fournisseurs, la plus proche échéance d'abord.
  supplierInvoices() {
    return this.http.get<SupplierLedger>('/api/supplier-invoices');
  }

  // Payer un fournisseur (admin seulement, le serveur le vérifie aussi).
  paySupplier(supplierInvoiceId: number, payment: NewSupplierPayment) {
    return this.http.post<SupplierInvoice>(`/api/supplier-invoices/${supplierInvoiceId}/payments`, payment);
  }
}
