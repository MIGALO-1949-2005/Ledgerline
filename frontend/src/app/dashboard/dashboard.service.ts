import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';

export interface Dashboard {
  month: string;
  revenueExclVat: string;
  collected: string;
  outstanding: string;
  overdueInvoices: number;
  orders: number;
  quotesWaiting: number;
  stockAlerts: number;
  revenueByMonth: { month: string; exclVat: string }[];
  topProducts: { reference: string; name: string; quantity: string; exclVat: string }[];
}

@Injectable({ providedIn: 'root' })
export class DashboardService {
  private readonly http = inject(HttpClient);

  dashboard(month: string) {
    return this.http.get<Dashboard>('/api/dashboard', { params: { month } });
  }
}
