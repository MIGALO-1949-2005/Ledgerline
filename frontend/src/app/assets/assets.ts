import { DatePipe, formatDate } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { ConfirmService } from '../confirm/confirm.service';
import { DateField } from '../date-field/date-field';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { AssetsService, CATEGORIES, Category, FixedAsset } from './assets.service';
import { EmptyState } from '../empty';
import { Skeleton } from '../skeleton';

// Immobilisations : un bien acheté pour durer (ordinateur, bureau, voiture) et son plan d'amortissement.
@Component({
  selector: 'app-assets',
  imports: [Skeleton, EmptyState, DateField, DatePipe, ReactiveFormsModule],
  templateUrl: './assets.html',
  styleUrl: '../invoicing/invoicing.css',
})
export class Assets {
  private readonly service = inject(AssetsService);
  private readonly confirm = inject(ConfirmService);
  private readonly today = new Date();

  protected readonly categories = CATEGORIES;
  protected readonly maxDate = formatDate(this.today, 'yyyy-MM-dd', 'en');
  protected readonly years = [0, 1, 2, 3].map((back) => this.today.getFullYear() - back);
  protected readonly form = inject(NonNullableFormBuilder).group({
    name: [''],
    category: ['INFORMATIQUE' as Category],
    acquiredOn: [this.maxDate],
    cost: [''],
    vatRate: ['20'],
    usefulLifeYears: [3],
  });
  protected readonly year = signal(this.today.getFullYear());

  protected readonly assets = signal<FixedAsset[] | null>(null);
  protected readonly error = signal('');
  protected readonly status = signal('');
  protected readonly busy = signal(false);

  constructor() {
    this.load();
  }

  private load() {
    this.service.list().subscribe({
      next: (list) => this.assets.set(list),
      error: () => this.error.set('Impossible de charger les immobilisations.'),
    });
  }

  protected label(category: Category) {
    return CATEGORIES.find((c) => c.value === category)?.label ?? category;
  }

  protected create() {
    if (this.busy()) return;
    const value = this.form.getRawValue();
    this.busy.set(true);
    this.error.set('');
    this.status.set('');
    this.service.create({ ...value, cost: value.cost.trim().replace(',', '.'), usefulLifeYears: Number(value.usefulLifeYears) })
      .subscribe({
        next: (a) => {
          this.busy.set(false);
          this.status.set(`« ${a.name} » enregistré : ${a.cost} HT à l'actif, ${a.vat} de TVA récupérable.`);
          this.form.reset();
          this.load();
        },
        error: (e: HttpErrorResponse) => {
          this.busy.set(false);
          const err = e.error ?? {};
          this.error.set(err.message ?? err.name ?? err.cost ?? err.acquiredOn ?? err.usefulLifeYears ?? 'Enregistrement refusé.');
        },
      });
  }

  protected setYear(event: Event) {
    this.year.set(Number((event.target as HTMLSelectElement).value));
  }

  // Une écriture par bien, qui ne se défait pas : on demande confirmation.
  protected async depreciate() {
    const year = this.year();
    const ok = await this.confirm.ask({
      title: `Passer les dotations de ${year} ?`,
      message: `Une écriture d'amortissement par bien, datée du 31/12/${year}. Elle ne se défait pas.`,
      confirm: 'Passer les dotations',
    });
    if (!ok) return;
    this.error.set('');
    this.status.set('');
    this.service.depreciate(year).subscribe({
      next: (r) => {
        this.status.set(`Dotations ${r.year} passées : ${r.assets} bien(s), ${r.total} DH en charge.`);
        this.load();
      },
      error: (e: HttpErrorResponse) => this.error.set(e.error?.message ?? 'Dotations refusées.'),
    });
  }
}
