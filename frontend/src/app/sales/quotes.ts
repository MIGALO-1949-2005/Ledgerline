import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { Partner, PartnerService } from '../contacts/partner.service';
import { Product, ProductService } from '../products/product.service';
import { Quote, STATUS_LABEL, SalesService } from './sales.service';

const QUANTITY = /^\d+(\.\d{1,3})?$/;

@Component({
  selector: 'app-quotes',
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './quotes.html',
  styleUrl: './sales.css',
})
export class Quotes {
  private readonly sales = inject(SalesService);
  private readonly router = inject(Router);
  private readonly fb = inject(NonNullableFormBuilder);

  protected readonly canEdit = inject(AuthService).hasRole('ADMIN', 'COMMERCIAL');
  protected readonly statusLabel = STATUS_LABEL;
  protected readonly quotes = signal<Quote[]>([]);
  protected readonly partners = signal<Partner[]>([]);
  protected readonly clients = computed(() => this.partners().filter((p) => p.type === 'CLIENT'));
  protected readonly products = signal<Product[]>([]);
  protected readonly error = signal('');

  // Un FormArray = une liste de lignes qu'on peut allonger ou raccourcir.
  protected readonly form = this.fb.group({
    partnerId: [0, Validators.min(1)],
    lines: this.fb.array([this.newLine()]),
  });

  constructor() {
    this.sales.quotes().subscribe({
      next: (list) => this.quotes.set(list),
      error: () => this.error.set('Impossible de charger les devis.'),
    });
    if (this.canEdit) {
      inject(PartnerService).search('').subscribe((list) => this.partners.set(list));
      inject(ProductService).list().subscribe((list) => this.products.set(list));
    }
  }

  private newLine() {
    return this.fb.group({
      productId: [0, Validators.min(1)],
      quantity: ['1', [Validators.required, Validators.pattern(QUANTITY), Validators.min(0.001)]],
    });
  }

  protected addLine() {
    this.form.controls.lines.push(this.newLine());
  }

  protected removeLine(index: number) {
    this.form.controls.lines.removeAt(index);
  }

  protected create() {
    this.form.markAllAsTouched();
    if (this.form.invalid) {
      this.error.set('Choisis un client, et pour chaque ligne un produit et une quantité positive (3 décimales max).');
      return;
    }
    this.error.set('');
    this.sales.create(this.form.getRawValue()).subscribe({
      next: (quote) => this.router.navigate(['/quotes', quote.id]),
      error: (e: HttpErrorResponse) => this.error.set(e.error?.message ?? 'Devis refusé par le serveur.'),
    });
  }
}
