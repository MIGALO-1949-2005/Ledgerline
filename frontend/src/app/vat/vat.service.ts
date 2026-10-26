import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';

export interface VatRow {
  rate: string;
  base: string;
  vat: string;
}

// L'état de TVA calculé par le serveur (VatService.VatReport). Montants en texte, jamais recalculés ici.
export interface VatReport {
  from: string;
  to: string;
  collected: VatRow[];
  totalCollected: string;
  deductible: VatRow[];
  totalDeductible: string;
  toPay: string; // > 0 : à verser à l'État
  credit: string; // > 0 : crédit de TVA à reporter
}

export type PeriodKind = 'MONTH' | 'QUARTER';

// « Octobre 2026 » → 2026-10-01 … 2026-10-31 ; « T4 2026 » → 2026-10-01 … 2026-12-31.
// new Date(année, mois, 0) = dernier jour du mois précédent : gère février et les années bissextiles.
export function periodOf(kind: PeriodKind, year: number, n: number): { from: string; to: string } {
  const firstMonth = kind === 'MONTH' ? n : (n - 1) * 3 + 1;
  const lastMonth = kind === 'MONTH' ? n : firstMonth + 2;
  const lastDay = new Date(year, lastMonth, 0).getDate();
  const two = (v: number) => String(v).padStart(2, '0');
  return { from: `${year}-${two(firstMonth)}-01`, to: `${year}-${two(lastMonth)}-${two(lastDay)}` };
}

@Injectable({ providedIn: 'root' })
export class VatService {
  private readonly http = inject(HttpClient);

  report(from: string, to: string) {
    return this.http.get<VatReport>('/api/vat', { params: { from, to } });
  }
}
