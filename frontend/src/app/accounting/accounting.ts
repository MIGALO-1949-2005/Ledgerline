import { DatePipe, NgTemplateOutlet } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable, toSignal } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { Observable, catchError, map, of, switchMap } from 'rxjs';
import { periodOf } from '../vat/vat.service';
import { saveFile } from '../download';
import { ConfirmService } from '../confirm/confirm.service';
import { DateField } from '../date-field/date-field';
import { Icon } from '../icon';
import {
  AccountingService,
  Account,
  BalanceSheet,
  Closings,
  Entry,
  IncomeStatement,
  JOURNAL_LABEL,
  Journal,
  Ledger,
  TrialBalance,
} from './accounting.service';

type Tab = 'journal' | 'ledger' | 'balance' | 'sheet' | 'cpc' | 'closing';
import { EmptyState } from '../empty';

// Ce que la vue affiche : une seule réponse à la fois, celle de l'onglet ouvert.
type View =
  | { tab: 'journal'; entries: Entry[] }
  | { tab: 'ledger'; ledger: Ledger }
  | { tab: 'balance'; balance: TrialBalance }
  | { tab: 'sheet'; sheet: BalanceSheet }
  | { tab: 'cpc'; cpc: IncomeStatement }
  | { tab: 'closing'; closings: Closings };

// Comptabilité CGNC (admin) : les écritures se passent toutes seules ; cet écran sert à les lire.
@Component({
  selector: 'app-accounting',
  imports: [EmptyState, DateField, DatePipe, Icon, NgTemplateOutlet, ReactiveFormsModule],
  templateUrl: './accounting.html',
  styleUrl: './accounting.css',
})
export class Accounting {
  private readonly accounting = inject(AccountingService);
  private readonly confirm = inject(ConfirmService);
  private readonly today = new Date();

  protected readonly journalLabel = JOURNAL_LABEL;
  protected readonly journals = Object.keys(JOURNAL_LABEL) as Journal[];
  protected readonly tab = signal<Tab>('journal');
  protected readonly accounts = toSignal(this.accounting.accounts(), { initialValue: [] as Account[] });

  // Par défaut : le mois en cours.
  private readonly month = periodOf('MONTH', this.today.getFullYear(), this.today.getMonth() + 1);
  protected readonly filters = inject(NonNullableFormBuilder).group({
    from: [this.month.from],
    to: [this.month.to],
    journal: ['' as Journal | ''],
    account: ['3421'],
  });
  private readonly filterValues = toSignal(this.filters.valueChanges, { initialValue: this.filters.getRawValue() });

  // Un compteur qu'on incrémente pour forcer un rechargement (après le rattrapage).
  private readonly refresh = signal(0);
  private readonly query = computed(() => ({
    ...this.filters.getRawValue(),
    ...this.filterValues(),
    tab: this.tab(),
    refresh: this.refresh(),
  }));

  protected readonly view = signal<View | null>(null);
  protected readonly error = signal('');
  protected readonly status = signal('');
  protected readonly busy = signal(false);

  constructor() {
    toObservable(this.query)
      .pipe(
        switchMap((q) => {
          if (q.tab === 'closing') {
            return this.accounting.closings().pipe(
              map((closings): View => ({ tab: 'closing', closings })),
              catchError(() => of(null)),
            );
          }
          // Une date vide ou une période à l'envers : on n'interroge pas le serveur.
          if (!q.from || !q.to || q.to < q.from) return of(null);
          const request: Observable<View> =
            q.tab === 'journal'
              ? this.accounting.journal(q.from, q.to, q.journal).pipe(map((entries) => ({ tab: 'journal' as const, entries })))
              : q.tab === 'ledger'
                ? this.accounting.ledger(q.account, q.from, q.to).pipe(map((ledger) => ({ tab: 'ledger' as const, ledger })))
                : q.tab === 'balance'
                  ? this.accounting.trialBalance(q.from, q.to).pipe(map((balance) => ({ tab: 'balance' as const, balance })))
                  : q.tab === 'sheet'
                    ? this.accounting.balanceSheet(q.to).pipe(map((sheet) => ({ tab: 'sheet' as const, sheet })))
                    : this.accounting.incomeStatement(q.from, q.to).pipe(map((cpc) => ({ tab: 'cpc' as const, cpc })));
          return request.pipe(
            catchError(() => {
              this.error.set('Impossible de charger la comptabilité (période d\'un an au plus).');
              return of(null);
            }),
          );
        }),
        takeUntilDestroyed(),
      )
      .subscribe((view) => {
        if (view) this.error.set('');
        this.view.set(view);
      });
  }

  // Depuis la balance : un clic sur un compte ouvre son grand livre, sur la même période.
  protected openLedger(account: string) {
    this.filters.controls.account.setValue(account);
    this.tab.set('ledger');
  }

  protected catchUp() {
    if (this.busy()) return;
    this.busy.set(true);
    this.status.set('');
    this.accounting.catchUp().subscribe({
      next: ({ documents }) => {
        this.busy.set(false);
        this.status.set(
          documents === 0 ? 'Rien à rattraper : chaque document a déjà son écriture.' : `${documents} écriture(s) créée(s).`,
        );
        this.refresh.update((n) => n + 1);
      },
      error: () => {
        this.busy.set(false);
        this.error.set('Le rattrapage a échoué.');
      },
    });
  }

  // Export pour l'expert-comptable : le journal ou la balance de la période affichée.
  protected exportCsv(kind: 'journal' | 'balance') {
    const { from, to } = this.filters.getRawValue();
    const request = kind === 'journal' ? this.accounting.journalCsv(from, to) : this.accounting.trialBalanceCsv(from, to);
    request.subscribe({
      next: (blob) => saveFile(blob, `${kind}-${from}-${to}.csv`),
      error: () => this.error.set('Impossible de créer le fichier (période d’un an au plus).'),
    });
  }

  // Clôturer une année : irréversible, donc on demande confirmation.
  protected async closeYear(year: number) {
    const ok = await this.confirm.ask({
      title: `Clôturer l'exercice ${year} ?`,
      message: `Plus aucune écriture ne sera possible en ${year}. On ne peut pas revenir en arrière.`,
      confirm: `Clôturer ${year}`,
    });
    if (!ok) return;
    this.status.set('');
    this.error.set('');
    this.accounting.close(year).subscribe({
      next: (c) => {
        this.status.set(`Exercice ${c.year} clôturé : résultat de ${c.result} reporté à nouveau.`);
        this.refresh.update((n) => n + 1);
      },
      error: (e: HttpErrorResponse) => this.error.set(e.error?.message ?? 'Clôture refusée.'),
    });
  }

  // Le bilan se lit à la date « Au » ; le CPC sur toute la période.
  protected downloadPdf() {
    const { from, to } = this.filters.getRawValue();
    const request =
      this.tab() === 'sheet' ? this.accounting.balanceSheetPdf(to) : this.accounting.incomeStatementPdf(from, to);
    const name = this.tab() === 'sheet' ? `bilan-${to}.pdf` : `cpc-${from}-${to}.pdf`;
    request.subscribe({
      next: (blob) => saveFile(blob, name),
      error: () => this.error.set('Impossible de créer le PDF.'),
    });
  }

  // « -120.00 » → solde créditeur de 120.00 ; affiché sans signe avec D ou C, comme sur un grand livre papier.
  protected side(balance: string) {
    if (balance.startsWith('-')) return `${balance.slice(1)} C`;
    return balance === '0.00' ? '0.00' : `${balance} D`;
  }

  protected amount(value: string) {
    return value === '0.00' ? '' : value;
  }
}
