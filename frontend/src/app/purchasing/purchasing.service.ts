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
  overdue: boolean;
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

  registerInvoice(purchaseId: number, invoice: NewSupplierInvoice) {
    return this.http.post<SupplierInvoice>(`/api/purchases/${purchaseId}/supplier-invoice`, invoice);
  }

  // Toutes les factures fournisseurs, la plus proche échéance d'abord.
  supplierInvoices() {
    return this.http.get<SupplierInvoice[]>('/api/supplier-invoices');
  }
}
