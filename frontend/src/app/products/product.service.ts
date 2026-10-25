import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';

// Les montants restent en texte ("85.00"), comme l'API les envoie : pas d'arrondi JavaScript.
export interface Product {
  id: number;
  reference: string;
  name: string;
  unit: 'M2' | 'PIECE';
  unitPrice: string;
  vatRate: string;
}

export type NewProduct = Omit<Product, 'id'>;

@Injectable({ providedIn: 'root' })
export class ProductService {
  private readonly http = inject(HttpClient);

  list() {
    return this.http.get<Product[]>('/api/products');
  }

  create(product: NewProduct) {
    return this.http.post<Product>('/api/products', product);
  }
}
