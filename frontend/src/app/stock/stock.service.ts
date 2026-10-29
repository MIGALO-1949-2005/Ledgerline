import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';

export type MoveType = 'IN' | 'OUT';

// Quantités en texte ("7.5") : calculées par la base, l'écran ne fait que les afficher.
export interface StockLevel {
  productId: number;
  reference: string;
  name: string;
  unit: string;
  available: string; // stock physique, dans l'entrepôt
  toDeliver: string; // commandé, pas encore livré
  forecast: string; // prévu = physique − à livrer (peut être négatif)
  minStock: string;
  alert: 'RUPTURE' | 'BAS' | null; // calculée sur le prévu
  // Coût moyen pondéré d'une unité (4 décimales) et valeur du stock disponible, calculés par le serveur.
  avgCost: string;
  value: string;
}

export interface StockMove {
  id: number;
  productId: number;
  type: MoveType;
  quantity: string;
  reason: string;
  createdAt: string;
  unitCost: string | null; // coût figé au moment du mouvement ; null = mouvement d'avant le calcul des coûts
}

export interface NewMove {
  productId: number;
  type: MoveType;
  quantity: string;
  reason: string;
}

// Une feuille d'inventaire : pour chaque produit compté, le théorique, le compté et l'écart (compté − théorique),
// valorisé au coût moyen par le serveur. Montants et quantités en texte.
export interface InventoryLine {
  productId: number;
  reference: string;
  name: string;
  unit: string;
  expected: string;
  counted: string;
  difference: string;
  unitCost: string;
  differenceValue: string;
}

export interface Inventory {
  id: number;
  number: string;
  countedOn: string;
  lines: InventoryLine[];
  totalDifferenceValue: string;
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

  inventories() {
    return this.http.get<Inventory[]>('/api/stock/inventories');
  }

  count(lines: { productId: number; counted: string }[]) {
    return this.http.post<Inventory>('/api/stock/inventories', { lines });
  }

  setMinStock(productId: number, minStock: string) {
    return this.http.put<StockLevel>(`/api/stock/${productId}/min-stock`, { minStock });
  }
}
