import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';

export type PartnerType = 'CLIENT' | 'SUPPLIER';

export interface Partner {
  id: number;
  type: PartnerType;
  name: string;
  city: string | null;
  phone: string | null;
  email: string | null;
  // Identifiants légaux marocains, facultatifs : ICE (15 chiffres), IF, RC.
  ice: string | null;
  taxId: string | null;
  tradeRegister: string | null;
}

export type NewPartner = Omit<Partner, 'id'>;

@Injectable({ providedIn: 'root' })
export class PartnerService {
  private readonly http = inject(HttpClient);

  search(q: string) {
    return this.http.get<Partner[]>('/api/partners', { params: q ? { q } : {} });
  }

  create(partner: NewPartner) {
    return this.http.post<Partner>('/api/partners', partner);
  }

  // Remplace toutes les valeurs du contact. Les factures déjà émises gardent leur copie (nom, ICE).
  update(id: number, partner: NewPartner) {
    return this.http.put<Partner>(`/api/partners/${id}`, partner);
  }
}
