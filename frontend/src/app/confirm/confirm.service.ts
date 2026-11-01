import { Injectable, signal } from '@angular/core';

// Ce que la fenêtre de confirmation affiche.
export interface ConfirmRequest {
  title: string; // la question : « Clôturer l'exercice 2025 ? »
  message: string; // ce qui va se passer, en une phrase
  confirm: string; // le verbe du bouton : « Clôturer l'exercice »
}

// Remplace confirm() du navigateur : une seule fenêtre dans l'appli (<app-confirm-dialog> dans app.html),
// que n'importe quelle page ouvre avec « await confirmService.ask({...}) » → true (confirmé) ou false (annulé).
@Injectable({ providedIn: 'root' })
export class ConfirmService {
  readonly request = signal<ConfirmRequest | null>(null);
  private resolve: ((ok: boolean) => void) | null = null;

  ask(request: ConfirmRequest): Promise<boolean> {
    this.resolve?.(false); // une seule question à la fois : la précédente compte comme « Annuler »
    this.request.set(request);
    return new Promise((resolve) => (this.resolve = resolve));
  }

  answer(ok: boolean) {
    this.resolve?.(ok);
    this.resolve = null;
    this.request.set(null);
  }
}
