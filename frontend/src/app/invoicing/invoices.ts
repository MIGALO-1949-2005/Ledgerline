import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { DateField } from '../date-field/date-field';
import { takeUntilDestroyed, toObservable, toSignal } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { catchError, debounceTime, map, of, switchMap, tap } from 'rxjs';
import { saveFile } from '../download';
import { Icon } from '../icon';
import { Page, Pager } from '../pager';
import { InvoiceQuery, InvoiceSort, InvoiceStatus, InvoiceSummary, InvoicingService, STATUS_LABEL } from './invoicing.service';
import { EmptyState } from '../empty';
import { Skeleton } from '../skeleton';

// La liste ne trie et ne filtre rien elle-même : elle envoie ses choix au serveur et affiche la page reçue.
@Component({
  selector: 'app-invoices',
  imports: [Skeleton, EmptyState, DateField, DatePipe, Icon, ReactiveFormsModule, RouterLink, Pager],
  templateUrl: './invoices.html',
  styleUrl: './invoicing.css',
})
export class Invoices {
  private readonly invoicing = inject(InvoicingService);

  protected readonly statusLabel = STATUS_LABEL;
  protected readonly statuses = Object.keys(STATUS_LABEL) as InvoiceStatus[];
  protected readonly filters = inject(NonNullableFormBuilder).group({
    q: [''],
    status: ['' as InvoiceQuery['status']],
    from: [''],
    to: [''],
  });
  protected readonly sort = signal<InvoiceSort>('number');
  protected readonly dir = signal<'asc' | 'desc'>('desc');
  protected readonly pageIndex = signal(0);

  // debounceTime : on attend 300 ms sans frappe avant d'interroger le serveur. Un nouveau filtre ramène en page 1.
  private readonly filterValues = toSignal(
    this.filters.valueChanges.pipe(
      debounceTime(300),
      map(() => this.filters.getRawValue()),
      tap(() => this.pageIndex.set(0)),
    ),
    { initialValue: this.filters.getRawValue() },
  );

  private readonly query = computed<InvoiceQuery>(() => ({
    ...this.filterValues(),
    sort: this.sort(),
    dir: this.dir(),
    page: this.pageIndex(),
  }));

  protected readonly result = signal<Page<InvoiceSummary> | null>(null);
  protected readonly overdueCount = signal(0);
  protected readonly error = signal('');

  constructor() {
    // switchMap : si on change de filtre pendant un chargement, l'ancienne réponse est abandonnée.
    toObservable(this.query)
      .pipe(
        switchMap((q) =>
          this.invoicing.invoices(q).pipe(
            catchError(() => {
              this.error.set('Impossible de charger les factures.');
              return of(null);
            }),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((page) => {
        if (page) this.error.set('');
        this.result.set(page);
      });
    this.invoicing.overdue().subscribe((list) => this.overdueCount.set(list.length));
  }

  // Un clic sur la même colonne inverse le sens ; une autre colonne repart en ordre croissant.
  protected sortBy(column: InvoiceSort) {
    if (this.sort() === column) {
      this.dir.update((d) => (d === 'asc' ? 'desc' : 'asc'));
    } else {
      this.sort.set(column);
      this.dir.set('asc');
    }
    this.pageIndex.set(0);
  }

  protected ariaSort(column: InvoiceSort) {
    if (this.sort() !== column) return 'none';
    return this.dir() === 'asc' ? 'ascending' : 'descending';
  }

  protected exportCsv() {
    this.invoicing.exportCsv(this.query()).subscribe({
      next: (blob) => saveFile(blob, 'factures.csv'),
      error: () => this.error.set("L'export a échoué."),
    });
  }
}
