import { Component, input, output } from '@angular/core';

// Une page de résultats renvoyée par le serveur (PageResponse.java).
export interface Page<T> {
  content: T[];
  page: number; // commence à 0
  size: number;
  totalElements: number;
  totalPages: number;
}

// « ← Précédente · Page 2 sur 7 (134 résultats) · Suivante → ». Le parent recharge la page demandée.
// Rien quand il n'y a aucun résultat : la liste affiche déjà son état vide.
@Component({
  selector: 'app-pager',
  template: `
    @if (page(); as p) {
      @if (p.totalElements) {
        <nav class="pager" aria-label="Pages">
          <button type="button" (click)="go.emit(p.page - 1)" [disabled]="p.page === 0">← Précédente</button>
          <span>Page {{ p.page + 1 }} sur {{ p.totalPages }} ({{ p.totalElements }} résultat(s))</span>
          <button type="button" (click)="go.emit(p.page + 1)" [disabled]="p.page + 1 >= p.totalPages">Suivante →</button>
        </nav>
      }
    }
  `,
  styles: `
    .pager {
      display: flex;
      gap: 0.8rem;
      align-items: center;
      margin-bottom: 1.2rem;
    }
  `,
})
export class Pager {
  readonly page = input<Page<unknown> | null>(null);
  readonly go = output<number>();
}
