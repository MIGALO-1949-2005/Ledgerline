import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable, toSignal } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { catchError, debounceTime, of, switchMap, tap } from 'rxjs';
import { Page, Pager } from '../pager';
import { AuditEvent, AuditService } from './audit.service';
import { EmptyState } from '../empty';
import { Skeleton } from '../skeleton';

// Qui a fait quoi et quand : lecture seule, réservée à l'admin (garde ici, vraie règle dans SecurityConfig).
@Component({
  selector: 'app-audit',
  imports: [Skeleton, EmptyState, DatePipe, ReactiveFormsModule, Pager],
  templateUrl: './audit.html',
  styleUrl: '../invoicing/invoicing.css',
})
export class Audit {
  private readonly audit = inject(AuditService);

  protected readonly actor = inject(NonNullableFormBuilder).control('');
  protected readonly pageIndex = signal(0);
  // Même principe que la liste des factures : on attend la fin de la frappe, puis on repart en page 1.
  private readonly actorValue = toSignal(
    this.actor.valueChanges.pipe(
      debounceTime(300),
      tap(() => this.pageIndex.set(0)),
    ),
    { initialValue: '' },
  );
  private readonly query = computed(() => ({ actor: this.actorValue(), page: this.pageIndex() }));

  protected readonly result = signal<Page<AuditEvent> | null>(null);
  protected readonly error = signal('');

  constructor() {
    toObservable(this.query)
      .pipe(
        switchMap((q) =>
          this.audit.page(q.actor, q.page).pipe(
            catchError(() => {
              this.error.set('Impossible de charger le journal.');
              return of(null);
            }),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((page) => this.result.set(page));
  }
}
