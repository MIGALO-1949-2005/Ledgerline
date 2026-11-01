import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { AuthService } from '../auth/auth.service';
import { Product, ProductService } from '../products/product.service';
import { Bom, ManufacturingOrder, ManufacturingService } from './manufacturing.service';
import { EmptyState } from '../empty';
import { Skeleton } from '../skeleton';

const QUANTITY = /^\d+(\.\d{1,3})?$/;

@Component({
  selector: 'app-manufacturing',
  imports: [Skeleton, EmptyState, DatePipe, ReactiveFormsModule],
  templateUrl: './manufacturing.html',
  styleUrl: '../sales/sales.css',
})
export class Manufacturing {
  private readonly service = inject(ManufacturingService);
  private readonly fb = inject(NonNullableFormBuilder);

  protected readonly canEdit = inject(AuthService).hasRole('ADMIN', 'MAGASINIER');
  protected readonly products = signal<Product[]>([]);
  protected readonly orders = signal<ManufacturingOrder[] | null>(null);
  protected readonly bom = signal<Bom | null>(null);
  protected readonly editingBom = signal(false);
  protected readonly busy = signal<number | null>(null);
  protected readonly error = signal('');
  protected readonly info = signal('');

  // Un produit ne peut pas être son propre composant : on le retire de la liste proposée.
  protected readonly components = computed(() => this.products().filter((p) => p.id !== this.bom()?.productId));

  protected readonly bomProduct = this.fb.control(0);
  protected readonly bomForm = this.fb.group({ lines: this.fb.array([this.newLine()]) });
  protected readonly planForm = this.fb.group({
    productId: [0, Validators.min(1)],
    quantity: ['1', [Validators.required, Validators.pattern(QUANTITY), Validators.min(0.001)]],
  });

  constructor() {
    inject(ProductService).list().subscribe((list) => this.products.set(list));
    this.loadOrders();
    // On écoute le CONTRÔLE (qui contient l'id du produit), pas l'événement HTML : avec [ngValue],
    // la valeur brute de la liste n'est pas l'id.
    this.bomProduct.valueChanges.pipe(takeUntilDestroyed()).subscribe((id) => this.showBom(id));
  }

  private loadOrders() {
    this.service.orders().subscribe((list) => this.orders.set(list));
  }

  private newLine(componentId = 0, quantity = '1') {
    return this.fb.group({
      componentId: [componentId, Validators.min(1)],
      quantity: [quantity, [Validators.required, Validators.pattern(QUANTITY), Validators.min(0.001)]],
    });
  }

  // --- Nomenclature ---

  private showBom(id: number) {
    this.editingBom.set(false);
    this.error.set('');
    this.info.set('');
    this.service.bom(id).subscribe((b) => this.bom.set(b));
  }

  protected editBom() {
    const lines = this.bomForm.controls.lines;
    lines.clear();
    for (const l of this.bom()?.lines ?? []) lines.push(this.newLine(l.componentId, l.quantity));
    if (!lines.length) lines.push(this.newLine());
    this.editingBom.set(true);
  }

  protected addComponent() {
    this.bomForm.controls.lines.push(this.newLine());
  }

  protected removeComponent(index: number) {
    this.bomForm.controls.lines.removeAt(index);
  }

  protected saveBom() {
    const product = this.bom();
    if (!product) return;
    if (this.bomForm.invalid) {
      this.error.set('Chaque composant doit avoir un produit et une quantité positive (3 décimales max).');
      return;
    }
    this.error.set('');
    this.service.setBom(product.productId, this.bomForm.getRawValue().lines).subscribe({
      next: (b) => {
        this.bom.set(b);
        this.editingBom.set(false);
        this.info.set(`Nomenclature de ${b.reference} enregistrée.`);
      },
      // 409 : boucle (le produit entrerait dans sa propre fabrication) ou composant en double.
      error: (e: HttpErrorResponse) => this.error.set(e.error?.message ?? 'Nomenclature refusée par le serveur.'),
    });
  }

  // --- Ordres de fabrication ---

  protected plan() {
    if (this.planForm.invalid) {
      this.error.set('Choisis un produit et une quantité positive (3 décimales max).');
      return;
    }
    this.error.set('');
    const { productId, quantity } = this.planForm.getRawValue();
    this.service.plan(productId, quantity).subscribe({
      next: (o) => {
        this.info.set(`Ordre ${o.number} planifié.`);
        this.loadOrders();
      },
      error: (e: HttpErrorResponse) => this.error.set(e.error?.message ?? 'Ordre refusé par le serveur.'),
    });
  }

  protected complete(order: ManufacturingOrder) {
    if (this.busy()) return;
    this.busy.set(order.id);
    this.error.set('');
    this.service.complete(order.id).subscribe({
      next: (o) => {
        this.busy.set(null);
        this.info.set(`${o.number} terminé : composants sortis du stock, ${o.quantity} ${o.reference} entré(s).`);
        this.loadOrders();
      },
      // 409 : il manque un composant ; rien n'a bougé.
      error: (e: HttpErrorResponse) => {
        this.busy.set(null);
        this.error.set(e.error?.message ?? 'Fabrication refusée par le serveur.');
      },
    });
  }
}
