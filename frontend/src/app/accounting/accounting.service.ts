import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';

export type Journal = 'VT' | 'AC' | 'BQ' | 'CA' | 'OD';

export const JOURNAL_LABEL: Record<Journal, string> = {
  VT: 'Ventes',
  AC: 'Achats',
  BQ: 'Banque',
  CA: 'Caisse',
  OD: 'Opérations diverses',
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

// États de synthèse : une rubrique (ex. « Actif circulant »), ses comptes et son total. Montants en chaîne.
export interface StatementLine {
  accountCode: string;
  accountName: string;
  amount: string;
}

export interface StatementSection {
  title: string;
  lines: StatementLine[];
  total: string;
}

export interface BalanceSheet {
  at: string;
  assets: StatementSection[];
  totalAssets: string;
  liabilities: StatementSection[];
  totalLiabilities: string;
}

// sections, dans l'ordre : produits / charges d'exploitation, financiers, non courants, puis l'impôt.
export interface IncomeStatement {
  from: string;
  to: string;
  sections: StatementSection[];
  operatingResult: string;
  financialResult: string;
  nonCurrentResult: string;
  netResult: string;
}

// Une année close : son résultat (produits − charges, négatif = perte) passé en report à nouveau.
export interface Closing {
  year: number;
  result: string;
  closedAt: string;
}

// next : la prochaine année à clôturer (null : aucune écriture).
export interface Closings {
  closed: Closing[];
  next: number | null;
}

export type AgedSide = 'CLIENTS' | 'FOURNISSEURS';

// Balance âgée (AgedBalanceService) : buckets dans l'ordre des labels (non échu, 1-30 j, … plus de 90 j).
export interface AgedRow {
  partner: string;
  documents: number;
  buckets: string[];
  total: string;
}

export interface AgedBalance {
  side: AgedSide;
  at: string;
  labels: string[];
  rows: AgedRow[];
  totals: string[];
  total: string;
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

  balanceSheet(at: string) {
    return this.http.get<BalanceSheet>('/api/accounting/balance-sheet', { params: { at } });
  }

  incomeStatement(from: string, to: string) {
    return this.http.get<IncomeStatement>('/api/accounting/income-statement', { params: { from, to } });
  }

  balanceSheetPdf(at: string) {
    return this.http.get('/api/accounting/balance-sheet/pdf', { params: { at }, responseType: 'blob' });
  }

  incomeStatementPdf(from: string, to: string) {
    return this.http.get('/api/accounting/income-statement/pdf', { params: { from, to }, responseType: 'blob' });
  }

  // Pour l'expert-comptable : fichiers CSV qu'Excel ouvre directement.
  journalCsv(from: string, to: string) {
    return this.http.get('/api/accounting/journal.csv', { params: { from, to }, responseType: 'blob' });
  }

  trialBalanceCsv(from: string, to: string) {
    return this.http.get('/api/accounting/trial-balance.csv', { params: { from, to }, responseType: 'blob' });
  }

  closings() {
    return this.http.get<Closings>('/api/accounting/closings');
  }

  // Irréversible : l'année ne reçoit plus aucune écriture ensuite.
  close(year: number) {
    return this.http.post<Closing>('/api/accounting/closings', null, { params: { year } });
  }

  agedBalance(side: AgedSide) {
    return this.http.get<AgedBalance>('/api/accounting/aged-balance', { params: { side } });
  }

  agedBalanceCsv(side: AgedSide) {
    return this.http.get('/api/accounting/aged-balance.csv', { params: { side }, responseType: 'blob' });
  }

  // Crée les écritures des documents d'avant la comptabilité. Sans danger si on le relance.
  catchUp() {
    return this.http.post<{ documents: number }>('/api/accounting/catch-up', null);
  }
}
