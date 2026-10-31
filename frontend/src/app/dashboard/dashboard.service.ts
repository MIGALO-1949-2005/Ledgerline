import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';

export interface MonthFigures {
  month: string;
  exclVat: string;
  inclVat: string;
  collected: string;
  outstanding: string;
  margin: string;
}

export interface Dashboard {
  month: string;
  revenueExclVat: string;
  collected: string;
  outstanding: string;
  overdueInvoices: number;
  orders: number;
  quotesWaiting: number;
  stockAlerts: number;
  // 12 mois : CA HT, facturé TTC, encaissé, reste à encaisser en fin de mois, marge brute (textes exacts du serveur).
  revenueByMonth: MonthFigures[];
  topProducts: { reference: string; name: string; quantity: string; exclVat: string }[];
  grossMargin: string; // marge des commandes du mois dont le coût est connu
  marginOrders: number; // combien de commandes comptent dans cette marge
  stockValue: string; // tout le stock disponible, au coût moyen
}

// La partie « Finances » (admin seulement). Les dettes sont positives : ce qu'on doit.
export interface Deadline {
  dueOn: string;
  kind: 'FOURNISSEUR' | 'SALAIRES' | 'CNSS' | 'IR';
  label: string;
  amount: string;
  late: boolean;
}

export interface Finance {
  month: string;
  at: string; // soldes à cette date : fin du mois, ou aujourd'hui pour le mois en cours
  bank: string;
  till: string;
  chequesToCash: string;
  receivables: string;
  supplierDebts: string;
  payrollDebts: string;
  monthResult: string;
  yearResult: string;
  deadlines: Deadline[];
}

// Prévision de trésorerie (CashForecastService) : 13 semaines, solde en fin de semaine.
export interface ForecastWeek {
  from: string;
  to: string;
  inflow: string;
  outflow: string;
  balance: string;
  negative: boolean;
}

export interface Forecast {
  at: string;
  opening: string; // banque + caisse aujourd'hui
  weeks: ForecastWeek[];
  lowest: string; // le solde le plus bas prévu…
  lowestOn: string; // …et à quelle date
}

@Injectable({ providedIn: 'root' })
export class DashboardService {
  private readonly http = inject(HttpClient);

  dashboard(month: string) {
    return this.http.get<Dashboard>('/api/dashboard', { params: { month } });
  }

  forecast() {
    return this.http.get<Forecast>('/api/dashboard/forecast');
  }

  finance(month: string) {
    return this.http.get<Finance>('/api/dashboard/finance', { params: { month } });
  }
}
