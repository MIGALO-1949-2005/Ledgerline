import { Component, DestroyRef, effect, inject, input, signal } from '@angular/core';

// Un montant qui « compte » de 0 jusqu'à sa valeur à l'arrivée des données (comme la vidéo de référence).
// Le dernier texte affiché est TOUJOURS le texte exact du serveur ; le nombre ne sert qu'à l'animation.
// Pas d'animation si l'utilisateur a demandé « réduire les animations » (ni dans les tests, sans matchMedia).
@Component({
  selector: 'app-count-up',
  template: `{{ shown() }}`,
})
export class CountUp {
  readonly value = input.required<string>();
  protected readonly shown = signal('');

  private frame = 0;

  constructor() {
    inject(DestroyRef).onDestroy(() => cancelAnimationFrame(this.frame));
    effect(() => this.run(this.value()));
  }

  private run(target: string) {
    cancelAnimationFrame(this.frame);
    const end = Number(target);
    const motionOk = typeof window.matchMedia === 'function' && window.matchMedia('(prefers-reduced-motion: no-preference)').matches;
    // Onglet en arrière-plan : le navigateur met les animations en pause, le chiffre resterait vide.
    if (!motionOk || document.hidden || !Number.isFinite(end) || end === 0) {
      this.shown.set(target);
      return;
    }
    const decimals = target.split('.')[1]?.length ?? 0;
    const duration = 700;
    const started = performance.now();
    const step = (now: number) => {
      const t = Math.min((now - started) / duration, 1);
      const eased = 1 - Math.pow(1 - t, 3); // freine à la fin : on lit le chiffre quand il se pose
      this.shown.set(t < 1 ? (end * eased).toFixed(decimals) : target);
      if (t < 1) this.frame = requestAnimationFrame(step);
    };
    this.frame = requestAnimationFrame(step);
  }
}
