import { DatePipe, formatDate } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { DateField } from '../date-field/date-field';
import { forkJoin } from 'rxjs';
import { BankService, BookLine, Reconciliation, StatementLine } from './bank.service';
import { EmptyState } from '../empty';
import { Skeleton } from '../skeleton';

// Comptes CGNC pour une opération que seule la banque connaît, selon le sens de l'argent.
const CHARGES = [
  { code: '6147', label: 'Frais bancaires (6147)' },
  { code: '6311', label: 'Agios (6311)' },
];
const INCOME = [{ code: '7381', label: 'Intérêts reçus (7381)' }];

// Rapprochement bancaire (admin) : importer le relevé CSV de la banque, pointer chaque opération avec son écriture
// 5141, et lire l'état de rapprochement à une date.
@Component({
  selector: 'app-bank',
  imports: [Skeleton, EmptyState, DateField, DatePipe],
  templateUrl: './bank.html',
  styleUrl: './bank.css',
})
export class Bank {
  private readonly bank = inject(BankService);

  protected readonly at = signal(formatDate(new Date(), 'yyyy-MM-dd', 'en'));
  protected readonly state = signal<Reconciliation | null>(null);
  // Le relevé du mois de la date choisie, pour voir (et défaire) ce qui est pointé.
  protected readonly statement = signal<StatementLine[] | null>(null);
  // Écritures 5141 libres, pour pointer à la main.
  private readonly free = signal<BookLine[]>([]);
  // L'opération du relevé qu'on est en train de pointer à la main.
  protected readonly picking = signal<StatementLine | null>(null);
  // Candidates : seulement les écritures du même montant (sinon le serveur refuserait).
  protected readonly candidates = computed(() => this.free().filter((b) => b.amount === this.picking()?.amount));
  protected readonly accounts = computed(() => (this.picking()?.amount.startsWith('-') ? CHARGES : INCOME));

  protected readonly status = signal('');
  protected readonly error = signal('');

  constructor() {
    this.load();
  }

  protected setAt(value: string) {
    if (!value) return;
    this.at.set(value);
    this.picking.set(null);
    this.load();
  }

  private load() {
    const at = this.at();
    forkJoin({
      state: this.bank.reconciliation(at),
      statement: this.bank.statement(`${at.slice(0, 8)}01`, at),
      free: this.bank.bookLines(at),
    }).subscribe({
      next: ({ state, statement, free }) => {
        this.state.set(state);
        this.statement.set(statement);
        this.free.set(free);
      },
      error: () => this.error.set('Impossible de charger le rapprochement.'),
    });
  }

  // Le navigateur lit le fichier choisi ; le serveur le contrôle ligne par ligne.
  protected async importFile(event: Event) {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    if (!file) return;
    this.clear();
    const csv = await file.text();
    input.value = ''; // pour pouvoir rechoisir le même fichier
    this.bank.importStatement(csv).subscribe({
      next: ({ imported, skipped }) => {
        this.status.set(`${imported} opération(s) importée(s)` + (skipped ? `, ${skipped} déjà présente(s).` : '.'));
        this.load();
      },
      error: (e: HttpErrorResponse) => this.error.set(e.error?.message ?? e.error?.csv ?? 'Relevé refusé.'),
    });
  }

  protected autoMatch() {
    this.clear();
    this.bank.autoMatch(this.at()).subscribe({
      next: ({ matched }) => {
        this.status.set(matched ? `${matched} opération(s) pointée(s) automatiquement.` : 'Rien à pointer sans ambiguïté.');
        this.load();
      },
      error: () => this.error.set('Le pointage automatique a échoué.'),
    });
  }

  protected pick(line: StatementLine) {
    this.picking.set(this.picking()?.id === line.id ? null : line);
  }

  protected match(book: BookLine) {
    const line = this.picking();
    if (!line) return;
    this.clear();
    this.bank.match(line.id, book.id).subscribe({
      next: () => {
        this.picking.set(null);
        this.status.set('Opération pointée.');
        this.load();
      },
      error: (e: HttpErrorResponse) => this.error.set(e.error?.message ?? 'Pointage refusé.'),
    });
  }

  protected book(account: string) {
    const line = this.picking();
    if (!line) return;
    this.clear();
    this.bank.book(line.id, account).subscribe({
      next: () => {
        this.picking.set(null);
        this.status.set(`Écriture passée en ${account} et pointée.`);
        this.load();
      },
      error: (e: HttpErrorResponse) => this.error.set(e.error?.message ?? 'Écriture refusée.'),
    });
  }

  protected unmatch(line: StatementLine) {
    this.clear();
    this.bank.unmatch(line.id).subscribe({
      next: () => {
        this.status.set('Opération dépointée.');
        this.load();
      },
      error: () => this.error.set('Impossible de dépointer.'),
    });
  }

  private clear() {
    this.status.set('');
    this.error.set('');
  }
}
