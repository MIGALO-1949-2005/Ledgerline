import { Component } from '@angular/core';

// Pendant le chargement d'une liste : des lignes grises qui pulsent, à la place des futures lignes.
// La place est déjà prise, donc la page ne « saute » pas quand les données arrivent ;
// et on n'affiche pas « Aucun… » avant de savoir. Un lecteur d'écran entend « Chargement… ».
// shortcut: si le chargement échoue, les lignes restent sous le message d'erreur de la page ;
// si ça gêne, mettre la liste à [] dans le « error: » de cette page.
@Component({
  selector: 'app-skeleton',
  host: { role: 'status' },
  template: `
    <span class="sr-only">Chargement…</span>
    @for (width of widths; track $index) {
      <span class="line" aria-hidden="true" [style.width.%]="width" [style.animation-delay.ms]="$index * 120"></span>
    }
  `,
  styles: `
    :host {
      display: block;
    }
    /* Une ligne grise par future ligne du tableau, de longueurs différentes, comme du vrai contenu. */
    .line {
      display: block;
      height: 0.75rem;
      margin: 1.1rem 0;
      border-radius: 9999px;
      background: var(--color-line);
      animation: ll-pulse 1.4s ease-in-out infinite;
    }
    @keyframes ll-pulse {
      50% {
        opacity: 0.45;
      }
    }
    .sr-only {
      position: absolute;
      width: 1px;
      height: 1px;
      overflow: hidden;
      clip-path: inset(50%);
      white-space: nowrap;
    }
  `,
})
export class Skeleton {
  protected readonly widths = [92, 76, 84, 60];
}
