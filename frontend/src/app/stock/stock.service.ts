import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';

export type MoveType = 'IN' | 'OUT';

// Quantités en texte ("7.5") : calculées par la base, l'écran ne fait que les afficher.
export interface StockLevel {
  productId: number;
  reference: string;
  name: string;
  unit: string;
  available: string;
  minStock: string;
  alert: 'RUPTURE' | 'BAS' | null;
}

export interface StockMove {
  id: number;
  productId: number;
  type: MoveType;
  quantity: string;
  reason: string;
  createdAt: string;
}

export interface NewMove {
  productId: number;
  type: MoveType;
  quantity: string;
  reason: string;
}

@Injectable({ providedIn: 'root' })
export class StockService {
  private readonly http = inject(HttpClient);

  levels() {
    return this.http.get<StockLevel[]>('/api/stock');
  }

  history(productId: number) {
    return this.http.get<StockMove[]>(`/api/stock/${productId}/moves`);
  }

  move(move: NewMove) {
    return this.http.post<StockMove>('/api/stock/moves', move);
  }

  setMinStock(productId: number, minStock: string) {
    return this.http.put<StockLevel>(`/api/stock/${productId}/min-stock`, { minStock });
  }
}
