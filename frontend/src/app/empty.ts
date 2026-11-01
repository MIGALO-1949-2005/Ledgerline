import { Component, input } from '@angular/core';
import { Icon } from './icon';

// Une liste vide : une icône, ce qu'on voit (heading), et quoi faire ensuite (le contenu, facultatif).
// tone="ok" : une liste vide qui est une bonne nouvelle (aucune facture en retard, aucune alerte).
// L'entrée s'appelle « heading » et pas « title » : l'attribut HTML title afficherait une bulle au survol.
@Component({
  selector: 'app-empty',
  imports: [Icon],
  template: `
    <span class="mark" [class.ok]="tone() === 'ok'"><app-icon [name]="icon()" [size]="20" /></span>
    <p class="heading">{{ heading() }}</p>
    <p class="hint"><ng-content /></p>
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 0.25rem;
      padding: 2rem 1rem;
      text-align: center;
      white-space: normal; /* les cellules de tableau ne passent pas à la ligne ; ici, si */
    }
    .mark {
      display: grid;
      place-items: center;
      width: 2.75rem;
      height: 2.75rem;
      margin-bottom: 0.5rem;
      border-radius: 0.75rem;
      background: var(--color-primary-soft);
      color: var(--color-primary);
    }
    .mark.ok {
      background: var(--color-success-soft);
      color: var(--color-success);
    }
    .heading {
      margin: 0;
      font-weight: 600;
      color: var(--color-ink);
    }
    .hint {
      margin: 0;
      max-width: 40ch;
      font-size: 0.875rem;
      color: var(--color-muted);
    }
    .hint:empty {
      display: none;
    }
  `,
})
export class EmptyState {
  readonly icon = input.required<string>();
  readonly heading = input.required<string>();
  readonly tone = input<'neutral' | 'ok'>('neutral');
}
