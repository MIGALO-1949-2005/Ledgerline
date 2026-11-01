import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { Partner, PartnerService } from '../contacts/partner.service';
import { Product, ProductService } from '../products/product.service';
import { StockService } from '../stock/stock.service';
import { Purchase, PurchasingService, STATUS_LABEL } from './purchasing.service';
import { EmptyState } from '../empty';
import { Skeleton } from '../skeleton';

const QUANTITY = /^\d+(\.\d{1,3})?$/;
const AMOUNT = /^\d+(\.\d{1,2})?$/;

@Component({
  selector: 'app-purchases',
  imports: [Skeleton, EmptyState, DatePipe, ReactiveFormsModule, RouterLink],
  templateUrl: './purchases.html',
  styleUrl: '../sales/sales.css',
})
export class Purchases {
  private readonly purchasing = inject(PurchasingService);
  private readonly stock = inject(StockService);
  private readonly router = inject(Router);
  private readonly fb = inject(NonNullableFormBuilder);

  protected readonly canEdit = inject(AuthService).hasRole('ADMIN', 'MAGASINIER');
  protected readonly statusLabel = STATUS_LABEL;
  protected readonly purchases = signal<Purchase[] | null>(null);
  private readonly partners = signal<Partner[]>([]);
  protected readonly suppliers = computed(() => this.partners().filter((p) => p.type === 'SUPPLIER'));
  protected readonly products = signal<Product[]>([]);
  protected readonly error = signal('');
  protected readonly info = signal('');

  protected readonly form = this.fb.group({
    supplierId: [0, Validators.min(1)],
    lines: this.fb.array([this.newLine()]),
  });

  constructor() {
    this.purchasing.purchases().subscribe({
      next: (list) => this.purchases.set(list),
      error: () => this.error.set('Impossible de charger les achats.'),
    });
    if (this.canEdit) {
      inject(PartnerService).search('').subscribe((list) => this.partners.set(list));
      inject(ProductService).list().subscribe((list) => this.products.set(list));
    }
  }

  private newLine(productId = 0, quantity = '1') {
    return this.fb.group({
      productId: [productId, Validators.min(1)],
      quantity: [quantity, [Validators.required, Validators.pattern(QUANTITY), Validators.min(0.001)]],
      unitCost: ['', [Validators.required, Validators.pattern(AMOUNT)]],
    });
  }

  protected addLine() {
    this.form.controls.lines.push(this.newLine());
  }

  protected removeLine(index: number) {
    this.form.controls.lines.removeAt(index);
  }

  // Une ligne par produit en alerte ; quantité proposée = le seuil (ou 1 si pas de seuil). Le coût reste à saisir.
  protected fillFromAlerts() {
    this.stock.levels().subscribe((levels) => {
      const alerts = levels.filter((l) => l.alert);
      if (!alerts.length) {
        this.info.set('Aucun produit en alerte : rien à préremplir.');
        return;
      }
      this.form.controls.lines.clear();
      for (const l of alerts) {
        this.form.controls.lines.push(this.newLine(l.productId, l.minStock !== '0' ? l.minStock : '1'));
      }
      this.info.set(`${alerts.length} produit(s) en alerte ajouté(s). Saisis le coût d'achat de chaque ligne.`);
    });
  }

  protected create() {
    this.form.markAllAsTouched();
    if (this.form.invalid) {
      this.error.set('Choisis un fournisseur, et pour chaque ligne un produit, une quantité positive et un coût (2 décimales max).');
      return;
    }
    this.error.set('');
    this.purchasing.create(this.form.getRawValue()).subscribe({
      next: (p) => this.router.navigate(['/purchases', p.id]),
      error: (e: HttpErrorResponse) => this.error.set(e.error?.message ?? 'Achat refusé par le serveur.'),
    });
  }
}
