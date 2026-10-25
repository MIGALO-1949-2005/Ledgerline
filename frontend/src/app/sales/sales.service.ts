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
  // La facture de la commande, si elle existe (null = pas encore facturée).
  invoiceId: number | null;
  invoiceNumber: string | null;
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
}
