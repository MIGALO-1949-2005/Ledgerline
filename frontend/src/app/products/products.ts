import { Component, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Product, ProductService } from './product.service';
import { AuthService } from '../auth/auth.service';
import { EmptyState } from '../empty';
import { Skeleton } from '../skeleton';

const AMOUNT = /^\d+(\.\d{1,2})?$/;

// Les cinq taux de TVA du Maroc (mêmes que MoroccanVat.java) : une liste plutôt qu'un champ libre.
const VAT_RATES = [
  { value: '20', label: '20 % (taux normal)' },
  { value: '14', label: '14 %' },
  { value: '10', label: '10 %' },
  { value: '7', label: '7 %' },
  { value: '0', label: '0 % (exonéré)' },
];

@Component({
  selector: 'app-products',
  imports: [Skeleton, EmptyState, ReactiveFormsModule],
  templateUrl: './products.html',
  styleUrl: './products.css',
})
export class Products {
  // Le serveur refuse de toute façon ; ici on évite juste d'afficher un formulaire inutile.
  protected readonly canAdd = inject(AuthService).hasRole('ADMIN', 'MAGASINIER');
  private readonly service = inject(ProductService);

  protected readonly vatRates = VAT_RATES;
  protected readonly products = signal<Product[] | null>(null);
  protected readonly error = signal('');

  protected readonly form = inject(NonNullableFormBuilder).group({
    reference: ['', Validators.required],
    name: ['', Validators.required],
    unit: ['PIECE' as Product['unit'], Validators.required],
    unitPrice: ['', [Validators.required, Validators.pattern(AMOUNT)]],
    vatRate: ['20', Validators.required],
  });

  constructor() {
    this.load();
  }

  private load() {
    this.service.list().subscribe({
      next: (list) => this.products.set(list),
      error: () => this.error.set('Impossible de charger les produits.'),
    });
  }

  protected add() {
    if (this.form.invalid) return;
    this.error.set('');
    this.service.create(this.form.getRawValue()).subscribe({
      next: () => {
        this.form.reset();
        this.load();
      },
      error: () => this.error.set('Produit refusé : référence déjà utilisée ou valeur invalide.'),
    });
  }
}
