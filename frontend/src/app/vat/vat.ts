import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable, toSignal } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { catchError, of, switchMap } from 'rxjs';
import { PeriodKind, VatReport, VatService, periodOf } from './vat.service';

const MONTHS = ['janvier', 'février', 'mars', 'avril', 'mai', 'juin', 'juillet', 'août', 'septembre', 'octobre', 'novembre', 'décembre'];

// État de TVA d'un mois ou d'un trimestre (au Maroc : déclaration mensuelle ou trimestrielle selon le chiffre d'affaires).
@Component({
  selector: 'app-vat',
  imports: [DatePipe, ReactiveFormsModule],
  templateUrl: './vat.html',
  styleUrl: '../invoicing/invoicing.css',
})
export class Vat {
  private readonly vat = inject(VatService);
  private readonly today = new Date();

  protected readonly months = MONTHS;
  protected readonly years = [0, 1, 2, 3].map((back) => this.today.getFullYear() - back);
  // Par défaut : le mois en cours (provisoire tant qu'il n'est pas fini).
  protected readonly form = inject(NonNullableFormBuilder).group({
    kind: ['MONTH' as PeriodKind],
    year: [this.today.getFullYear()],
    month: [this.today.getMonth() + 1],
    quarter: [Math.floor(this.today.getMonth() / 3) + 1],
  });

  private readonly choice = toSignal(this.form.valueChanges, { initialValue: this.form.getRawValue() });
  protected readonly period = computed(() => {
    const c = { ...this.form.getRawValue(), ...this.choice() };
    return periodOf(c.kind, Number(c.year), Number(c.kind === 'MONTH' ? c.month : c.quarter));
  });

  protected readonly report = signal<VatReport | null>(null);
  protected readonly error = signal('');

  constructor() {
    // switchMap : en changeant vite de période, seule la dernière réponse s'affiche.
    toObservable(this.period)
      .pipe(
        switchMap((p) =>
          this.vat.report(p.from, p.to).pipe(
            catchError(() => {
              this.error.set("Impossible de calculer l'état de TVA.");
              return of(null);
            }),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((report) => {
        if (report) this.error.set('');
        this.report.set(report);
      });
  }
}
