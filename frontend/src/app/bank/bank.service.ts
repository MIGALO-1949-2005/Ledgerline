import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';

// Une opération du relevé de la banque. amount : positif = argent reçu, négatif = argent sorti.
export interface StatementLine {
  id: number;
  date: string;
  label: string;
  amount: string;
  matched: boolean; // déjà pointée avec une écriture 5141
}

// Une ligne du compte 5141 Banques, au même signe que le relevé.
export interface BookLine {
  id: number;
  date: string;
  label: string;
  amount: string;
}

export interface Reconciliation {
  at: string;
  statementBalance: string;
  bookBalance: string;
  difference: string;
  unmatchedStatement: StatementLine[]; // à la banque, pas (encore) en comptabilité
  unmatchedBook: BookLine[]; // en comptabilité, pas (encore) à la banque
  reconciled: boolean; // l'écart est entièrement expliqué par ces deux listes
}

@Injectable({ providedIn: 'root' })
export class BankService {
  private readonly http = inject(HttpClient);

  importStatement(csv: string) {
    return this.http.post<{ imported: number; skipped: number }>('/api/bank/statement', { csv });
  }

  statement(from: string, to: string) {
    return this.http.get<StatementLine[]>('/api/bank/statement', { params: { from, to } });
  }

  reconciliation(at: string) {
    return this.http.get<Reconciliation>('/api/bank/reconciliation', { params: { at } });
  }

  bookLines(at: string) {
    return this.http.get<BookLine[]>('/api/bank/book-lines', { params: { at } });
  }

  autoMatch(at: string) {
    return this.http.post<{ matched: number }>('/api/bank/auto-match', null, { params: { at } });
  }

  match(statementLineId: number, journalLineId: number) {
    return this.http.post<StatementLine>(`/api/bank/statement/${statementLineId}/match`, { journalLineId });
  }

  // Frais, agios, intérêts reçus : le serveur crée l'écriture depuis la ligne du relevé et la pointe.
  book(statementLineId: number, account: string) {
    return this.http.post<StatementLine>(`/api/bank/statement/${statementLineId}/book`, { account });
  }

  unmatch(statementLineId: number) {
    return this.http.delete<StatementLine>(`/api/bank/statement/${statementLineId}/match`);
  }
}
