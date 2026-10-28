import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';

export type QuoteStatus = 'BROUILLON' | 'ENVOYE' | 'ACCEPTE' | 'COMMANDE';

// Montants et quantités en texte, calculés par le serveur en BigDecimal : l'écran ne fait que les afficher.
export interface QuoteLine {
  position: number;
  productId: number;
  reference: string;
  name: string;
  unit: string;
  quantity: string;
  unitPrice: string;
  vatRate: string;
  totalExclVat: string;
}

export interface Quote {
  id: number;
  number: string;
  partnerId: number;
  partnerName: string;
  status: QuoteStatus;
  createdAt: string;
  lines: QuoteLine[];
  totalExclVat: string;
  totalVat: string;
  totalInclVat: string;
  orderNumber: string | null;
}

export interface Order {
  id: number;
  number: string;
  quoteId: number;
  quoteNumber: string;
  partnerName: string;
  createdAt: string;
  totalInclVat: string;
  totalExclVat: string;
  // Calculés par le serveur ; null = coût inconnu (commande passée avant le calcul des coûts).
  costOfGoods: string | null;
  margin: string | null;
  marginRate: string | null;
  // Une commande livrée en plusieurs fois peut avoir plusieurs factures (vide = pas encore facturée).
  invoices: { id: number; number: string }[];
  delivery: DeliveryState;
  stockAtDelivery: boolean; // true : le stock (et donc le coût) sort à la livraison
}

export type DeliveryState = 'AUCUNE' | 'PARTIELLE' | 'COMPLETE';

export const DELIVERY_LABEL: Record<DeliveryState, string> = {
  AUCUNE: 'À livrer',
  PARTIELLE: 'Livrée en partie',
  COMPLETE: 'Livrée',
};

// Pour chaque ligne de la commande : commandé, déjà livré, reste à livrer (quantités en texte).
export interface OrderLineStatus {
  quoteLineId: number;
  reference: string;
  name: string;
  unit: string;
  ordered: string;
  delivered: string;
  remaining: string;
}

export interface DeliveryNote {
  id: number;
  number: string;
  deliveredOn: string;
  invoiceId: number | null; // null = livraison pas encore facturée
  invoiceNumber: string | null;
  lines: { reference: string; name: string; unit: string; quantity: string }[];
}

export interface Deliveries {
  orderId: number;
  orderNumber: string;
  partnerName: string;
  lines: OrderLineStatus[];
  notes: DeliveryNote[];
  state: DeliveryState;
}

export interface NewQuote {
  partnerId: number;
  lines: { productId: number; quantity: string }[];
}

// L'action qui fait passer à l'état suivant, et son libellé à l'écran.
export const NEXT_STEP: Partial<Record<QuoteStatus, { action: 'send' | 'accept' | 'order'; label: string }>> = {
  BROUILLON: { action: 'send', label: 'Marquer comme envoyé' },
  ENVOYE: { action: 'accept', label: 'Marquer comme accepté' },
  ACCEPTE: { action: 'order', label: 'Transformer en commande' },
};

export const STATUS_LABEL: Record<QuoteStatus, string> = {
  BROUILLON: 'Brouillon',
  ENVOYE: 'Envoyé',
  ACCEPTE: 'Accepté',
  COMMANDE: 'Commandé',
};

@Injectable({ providedIn: 'root' })
export class SalesService {
  private readonly http = inject(HttpClient);

  quotes() {
    return this.http.get<Quote[]>('/api/quotes');
  }

  quote(id: number) {
    return this.http.get<Quote>(`/api/quotes/${id}`);
  }

  create(quote: NewQuote) {
    return this.http.post<Quote>('/api/quotes', quote);
  }

  // Remplace le client et les lignes d'un brouillon (le serveur refuse si le devis est déjà envoyé).
  update(id: number, quote: NewQuote) {
    return this.http.put<Quote>(`/api/quotes/${id}`, quote);
  }

  advance(id: number, action: 'send' | 'accept' | 'order') {
    return this.http.post<Quote>(`/api/quotes/${id}/${action}`, null);
  }

  // Le PDF demande le jeton : un simple lien <a href> ne l'enverrait pas, donc on le télécharge via HttpClient.
  pdf(id: number) {
    return this.http.get(`/api/quotes/${id}/pdf`, { responseType: 'blob' });
  }

  orders() {
    return this.http.get<Order[]>('/api/orders');
  }

  deliveries(orderId: number) {
    return this.http.get<Deliveries>(`/api/orders/${orderId}/deliveries`);
  }

  // Crée un bon de livraison avec les quantités livrées aujourd'hui, ligne par ligne.
  deliver(orderId: number, lines: { quoteLineId: number; quantity: string }[]) {
    return this.http.post<Deliveries>(`/api/orders/${orderId}/deliveries`, { lines });
  }

  deliveryPdf(noteId: number) {
    return this.http.get(`/api/deliveries/${noteId}/pdf`, { responseType: 'blob' });
  }
}
