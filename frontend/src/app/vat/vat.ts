import { DatePipe, formatDate } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { ConfirmService } from '../confirm/confirm.service';
import { DateField, formatFrench } from '../date-field/date-field';
import { takeUntilDestroyed, toObservable, toSignal } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { catchError, of, switchMap } from 'rxjs';
import { Declaration, PeriodKind, VatReport, VatService, periodOf } from './vat.service';
import { EmptyState } from '../empty';
import { Skeleton } from '../skeleton';

const MONTHS = ['janvier', 'février', 'mars', 'avril', 'mai', 'juin', 'juillet', 'août', 'septembre', 'octobre', 'novembre', 'décembre'];

// État de TVA d'un mois ou d'un trimestre (au Maroc : déclaration mensuelle ou trimestrielle selon le chiffre d'affaires).
@Component({
  selector: 'app-vat',
  imports: [Skeleton, EmptyState, DateField, DatePipe, ReactiveFormsModule],
  templateUrl: './vat.html',
  styleUrl: '../invoicing/invoicing.css',
})
export class Vat {
  private readonly vat = inject(VatService);
  private readonly confirm = inject(ConfirmService);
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
  protected readonly status = signal('');
  protected readonly declarations = signal<Declaration[] | null>(null);
  protected readonly payDay = signal(formatDate(this.today, 'yyyy-MM-dd', 'en'));
  // La période choisie est-elle déjà couverte par une déclaration ?
  protected readonly declared = computed(() =>
    (this.declarations() ?? []).some((d) => d.from <= this.period().to && d.to >= this.period().from),
  );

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
    this.loadDeclarations();
  }

  private loadDeclarations() {
    this.vat.declarations().subscribe({ next: (list) => this.declarations.set(list) });
  }

  // Irréversible (une écriture comptable), donc on demande confirmation.
  protected async declare() {
    const p = this.period();
    const ok = await this.confirm.ask({
      title: 'Déclarer la TVA de cette période ?',
      message: `Du ${formatFrench(p.from, 'date')} au ${formatFrench(p.to, 'date')}. La déclaration ne se modifie plus ensuite.`,
      confirm: 'Déclarer la TVA',
    });
    if (!ok) return;
    this.status.set('');
    this.error.set('');
    this.vat.declare(p.from, p.to).subscribe({
      next: (d) => {
        this.status.set(
          d.toPay !== '0.00' ? `Déclarée : ${d.toPay} DH à payer.` : `Déclarée : crédit de TVA de ${d.newCredit} DH reporté.`,
        );
        this.loadDeclarations();
      },
      error: (e: HttpErrorResponse) => this.error.set(e.error?.message ?? 'Déclaration refusée.'),
    });
  }

  protected setPayDay(value: string) {
    if (value) this.payDay.set(value);
  }

  protected pay(d: Declaration) {
    this.status.set('');
    this.error.set('');
    this.vat.pay(d.id, this.payDay()).subscribe({
      next: (paid) => {
        this.status.set(`TVA payée : ${paid.toPay} DH.`);
        this.loadDeclarations();
      },
      error: (e: HttpErrorResponse) => this.error.set(e.error?.message ?? 'Paiement refusé.'),
    });
  }

  // Pas payée après la date limite : majorations possibles.
  protected late(d: Declaration) {
    return d.toPay !== '0.00' && (d.paidOn ?? formatDate(new Date(), 'yyyy-MM-dd', 'en')) > d.dueOn;
  }
}
