import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { Inventory, StockLevel, StockService } from './stock.service';
import { EmptyState } from '../empty';

const QUANTITY = /^\d+(\.\d{1,3})?$/;

// Inventaire : on saisit ce qu'on a compté (une case vide = produit pas compté). Le serveur calcule les écarts,
// en fait des mouvements de stock au coût moyen, et passe l'écriture de stock en comptabilité.
@Component({
  selector: 'app-inventory',
  imports: [EmptyState, DatePipe],
  templateUrl: './inventory.html',
  styleUrl: './stock.css',
})
export class InventoryPage {
  private readonly stock = inject(StockService);

  protected readonly levels = signal<StockLevel[]>([]);
  // Ce qui a été saisi, par produit (texte tel que tapé).
  protected readonly counts = signal<Record<number, string>>({});
  protected readonly countedProducts = computed(() => Object.values(this.counts()).filter((c) => c.trim() !== '').length);

  protected readonly history = signal<Inventory[]>([]);
  // La feuille affichée : celle qu'on vient de valider, ou une de l'historique.
  protected readonly sheet = signal<Inventory | null>(null);

  protected readonly error = signal('');
  protected readonly saved = signal('');
  protected readonly busy = signal(false);

  constructor() {
    this.load();
  }

  private load() {
    this.stock.levels().subscribe({
      next: (levels) => this.levels.set(levels),
      error: () => this.error.set('Impossible de charger le stock.'),
    });
    this.stock.inventories().subscribe({ next: (list) => this.history.set(list) });
  }

  protected setCount(productId: number, event: Event) {
    const value = (event.target as HTMLInputElement).value;
    this.counts.update((c) => ({ ...c, [productId]: value }));
  }

  protected invalid(productId: number) {
    const value = (this.counts()[productId] ?? '').trim();
    return value !== '' && !QUANTITY.test(value);
  }

  protected validate() {
    const lines = Object.entries(this.counts())
      .filter(([, counted]) => counted.trim() !== '')
      .map(([productId, counted]) => ({ productId: Number(productId), counted: counted.trim() }));
    if (lines.length === 0) {
      this.error.set('Saisis au moins une quantité comptée.');
      return;
    }
    if (lines.some((l) => !QUANTITY.test(l.counted))) {
      this.error.set('Quantité invalide : un nombre positif, 3 décimales au plus.');
      return;
    }
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    this.saved.set('');
    this.stock.count(lines).subscribe({
      next: (inventory) => {
        this.busy.set(false);
        this.saved.set(`Inventaire ${inventory.number} validé : ${inventory.lines.length} produit(s) compté(s).`);
        this.sheet.set(inventory);
        this.counts.set({});
        this.load();
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        this.error.set(e.error?.message ?? 'Inventaire refusé par le serveur.');
      },
    });
  }

  // « -3 » : il en manque ; « 4 » : on en a trouvé plus. Le signe + rend l'entrée visible.
  protected signed(value: string) {
    return value.startsWith('-') || value === '0' || value === '0.00' ? value : `+${value}`;
  }
}
