import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';

export interface ComponentLine {
  componentId: number;
  reference: string;
  name: string;
  unit: string;
  quantity: string;
}

export interface Bom {
  productId: number;
  reference: string;
  name: string;
  lines: ComponentLine[];
}

export interface ManufacturingOrder {
  id: number;
  number: string;
  productId: number;
  reference: string;
  name: string;
  unit: string;
  quantity: string;
  status: 'PLANIFIE' | 'TERMINE';
  createdAt: string;
  completedAt: string | null;
  components: ComponentLine[];
}

@Injectable({ providedIn: 'root' })
export class ManufacturingService {
  private readonly http = inject(HttpClient);

  bom(productId: number) {
    return this.http.get<Bom>(`/api/products/${productId}/bom`);
  }

  // Remplace toute la nomenclature (liste vide = le produit n'est plus fabriqué).
  setBom(productId: number, lines: { componentId: number; quantity: string }[]) {
    return this.http.put<Bom>(`/api/products/${productId}/bom`, { lines });
  }

  orders() {
    return this.http.get<ManufacturingOrder[]>('/api/manufacturing');
  }

  plan(productId: number, quantity: string) {
    return this.http.post<ManufacturingOrder>('/api/manufacturing', { productId, quantity });
  }

  complete(id: number) {
    return this.http.post<ManufacturingOrder>(`/api/manufacturing/${id}/complete`, null);
  }
}
