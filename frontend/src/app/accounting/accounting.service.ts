import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';

export type Journal = 'VT' | 'AC' | 'BQ' | 'CA';

export const JOURNAL_LABEL: Record<Journal, string> = {
  VT: 'Ventes',
  AC: 'Achats',
  BQ: 'Banque',
  CA: 'Caisse',
};

export interface Account {
  code: string;
  name: string;
}

// Une ligne est au débit OU au crédit : l'autre montant vaut « 0.00 ».
export interface EntryLine {
  accountCode: string;
  accountName: string;
  debit: string;
  credit: string;
}

export interface Entry {
  id: number;
  journal: Journal;
  journalTitle: string;
  date: string;
  label: string;
  lines: EntryLine[];
}

// balance : cumul débit − crédit ; un montant négatif (« -120.00 ») est un solde créditeur.
export interface LedgerLine {
  date: string;
  journal: Journal;
  label: string;
  debit: string;
  credit: string;
  balance: string;
}

export interface Ledger {
  accountCode: string;
  accountName: string;
  opening: string;
  lines: LedgerLine[];
  totalDebit: string;
  totalCredit: string;
  closing: string;
}

export interface TrialRow {
  accountCode: string;
  accountName: string;
  debit: string;
  credit: string;
  debitBalance: string;
  creditBalance: string;
}

export interface TrialBalance {
  rows: TrialRow[];
  totalDebit: string;
  totalCredit: string;
  totalDebitBalance: string;
  totalCreditBalance: string;
}

@Injectable({ providedIn: 'root' })
export class AccountingService {
  private readonly http = inject(HttpClient);

  accounts() {
    return this.http.get<Account[]>('/api/accounting/accounts');
  }

  // journal vide = tous les journaux.
  journal(from: string, to: string, journal: Journal | '') {
    const params: Record<string, string> = journal ? { from, to, journal } : { from, to };
    return this.http.get<Entry[]>('/api/accounting/journal', { params });
  }

  ledger(account: string, from: string, to: string) {
    return this.http.get<Ledger>('/api/accounting/ledger', { params: { account, from, to } });
  }

  trialBalance(from: string, to: string) {
    return this.http.get<TrialBalance>('/api/accounting/trial-balance', { params: { from, to } });
  }

  // Crée les écritures des documents d'avant la comptabilité. Sans danger si on le relance.
  catchUp() {
    return this.http.post<{ documents: number }>('/api/accounting/catch-up', null);
  }
}
