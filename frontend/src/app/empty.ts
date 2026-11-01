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
    /* Aligné à gauche, pas centré : dans un tableau large qui défile sur le côté,
       le centre du tableau peut être hors de vue. */
    :host {
      display: grid;
      grid-template-columns: auto 1fr;
      column-gap: 0.875rem;
      align-items: center;
      padding: 1.25rem 0;
      white-space: normal; /* les cellules de tableau ne passent pas à la ligne ; ici, si */
      max-width: min(30rem, calc(100vw - 4rem)); /* sur téléphone, le texte reste dans la partie visible */
    }
    .mark {
      grid-row: span 2;
      display: grid;
      place-items: center;
      width: 2.75rem;
      height: 2.75rem;
      border-radius: 0.75rem;
      background: var(--color-primary-soft);
      color: var(--color-primary);
    }
    .mark.ok {
      background: var(--color-success-soft);
      color: var(--color-success);
    }
    .heading {
      align-self: end;
      margin: 0;
      font-weight: 600;
      color: var(--color-ink);
    }
    :host(:has(.hint:empty)) .heading {
      grid-row: span 2;
      align-self: center;
    }
    .hint {
      align-self: start;
    }
    .hint {
      margin: 0;
      max-width: 36ch;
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
