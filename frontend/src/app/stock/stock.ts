import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { AuthService } from '../auth/auth.service';
import { MoveType, StockLevel, StockMove, StockService } from './stock.service';
import { EmptyState } from '../empty';

const QUANTITY = /^\d+(\.\d{1,3})?$/;

@Component({
  selector: 'app-stock',
  imports: [EmptyState, DatePipe, ReactiveFormsModule],
  templateUrl: './stock.html',
  styleUrl: './stock.css',
})
export class Stock {
  private readonly stock = inject(StockService);
  private readonly fb = inject(NonNullableFormBuilder);

  protected readonly canEdit = inject(AuthService).hasRole('ADMIN', 'MAGASINIER');
  protected readonly levels = signal<StockLevel[]>([]);
  protected readonly onlyAlerts = signal(false);
  protected readonly shown = computed(() => (this.onlyAlerts() ? this.levels().filter((l) => l.alert) : this.levels()));
  protected readonly alertCount = computed(() => this.levels().filter((l) => l.alert).length);

  protected readonly selected = signal<StockLevel | null>(null);
  protected readonly history = signal<StockMove[]>([]);

  protected readonly error = signal('');
  protected readonly saved = signal('');

  protected readonly moveForm = this.fb.group({
    productId: [0, Validators.min(1)],
    type: ['IN' as MoveType],
    quantity: ['', [Validators.required, Validators.pattern(QUANTITY), Validators.min(0.001)]],
    reason: ['', [Validators.required, Validators.maxLength(200)]],
  });

  // Dans un FormGroup : sans lui, (ngSubmit) n'existe pas et le navigateur rechargerait la page.
  protected readonly minStockForm = this.fb.group({
    minStock: ['', [Validators.required, Validators.pattern(QUANTITY)]],
  });

  constructor() {
    this.load();
  }

  private load() {
    this.stock.levels().subscribe({
      next: (levels) => {
        this.levels.set(levels);
        // Garde le produit ouvert à jour (nouveau stock, nouvelle alerte).
        const open = this.selected();
        if (open) this.selected.set(levels.find((l) => l.productId === open.productId) ?? null);
      },
      error: () => this.error.set('Impossible de charger le stock.'),
    });
  }

  protected toggleAlerts(event: Event) {
    this.onlyAlerts.set((event.target as HTMLInputElement).checked);
  }

  protected open(level: StockLevel) {
    if (this.selected()?.productId === level.productId) {
      this.selected.set(null);
      return;
    }
    this.selected.set(level);
    this.minStockForm.setValue({ minStock: level.minStock });
    this.history.set([]);
    this.stock.history(level.productId).subscribe((moves) => this.history.set(moves));
    if (this.canEdit) this.moveForm.controls.productId.setValue(level.productId);
  }

  protected addMove() {
    this.moveForm.markAllAsTouched();
    if (this.moveForm.invalid) {
      this.error.set('Choisis un produit, une quantité positive (3 décimales max) et un motif.');
      return;
    }
    this.error.set('');
    this.saved.set('');
    const move = this.moveForm.getRawValue();
    this.stock.move(move).subscribe({
      next: () => {
        this.saved.set(move.type === 'IN' ? 'Entrée enregistrée.' : 'Sortie enregistrée.');
        this.moveForm.patchValue({ quantity: '', reason: '' });
        this.moveForm.markAsUntouched();
        this.load();
        const open = this.selected();
        if (open?.productId === move.productId) {
          this.stock.history(open.productId).subscribe((moves) => this.history.set(moves));
        }
      },
      // 409 : le serveur refuse une sortie plus grande que le stock.
      error: (e: HttpErrorResponse) => this.error.set(e.error?.message ?? 'Mouvement refusé par le serveur.'),
    });
  }

  protected saveMinStock() {
    const open = this.selected();
    if (!open || this.minStockForm.invalid) {
      this.error.set('Seuil invalide : un nombre positif, 3 décimales max.');
      return;
    }
    this.error.set('');
    this.stock.setMinStock(open.productId, this.minStockForm.getRawValue().minStock).subscribe({
      next: () => {
        this.saved.set('Seuil enregistré.');
        this.load();
      },
      error: (e: HttpErrorResponse) => this.error.set(e.error?.minStock ?? e.error?.message ?? 'Seuil refusé.'),
    });
  }
}
