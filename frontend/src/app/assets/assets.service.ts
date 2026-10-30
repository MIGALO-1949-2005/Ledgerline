import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';

export type Category = 'INFORMATIQUE' | 'MOBILIER' | 'TRANSPORT';

export const CATEGORIES: { value: Category; label: string }[] = [
  { value: 'INFORMATIQUE', label: 'Matériel informatique (2355)' },
  { value: 'MOBILIER', label: 'Mobilier de bureau (2351)' },
  { value: 'TRANSPORT', label: 'Matériel de transport (2340)' },
];

// Une ligne du plan d'amortissement. booked : déjà passée en comptabilité.
export interface Annuity {
  year: number;
  amount: string;
  accumulated: string;
  netValue: string;
  booked: boolean;
}

// Montants en texte, calculés par le serveur (FixedAssetService), jamais recalculés ici.
export interface FixedAsset {
  id: number;
  name: string;
  category: Category;
  acquiredOn: string;
  cost: string; // HT
  vatRate: string;
  vat: string;
  usefulLifeYears: number;
  netBookValue: string; // coût − dotations passées
  plan: Annuity[];
}

export interface NewFixedAsset {
  name: string;
  category: Category;
  acquiredOn: string;
  cost: string;
  vatRate: string;
  usefulLifeYears: number;
}

export interface YearResult {
  year: number;
  assets: number;
  total: string;
}

@Injectable({ providedIn: 'root' })
export class AssetsService {
  private readonly http = inject(HttpClient);

  list() {
    return this.http.get<FixedAsset[]>('/api/fixed-assets');
  }

  create(asset: NewFixedAsset) {
    return this.http.post<FixedAsset>('/api/fixed-assets', asset);
  }

  depreciate(year: number) {
    return this.http.post<YearResult>('/api/fixed-assets/depreciation', null, { params: { year } });
  }
}
