import { Component, ElementRef, afterRenderEffect, inject, viewChild } from '@angular/core';
import { ConfirmService } from './confirm.service';

// La fenêtre elle-même. <dialog> + showModal() donne gratuitement ce qu'une fenêtre doit faire :
// le reste de la page devient inerte, Tab reste dans la fenêtre, Échap annule,
// et à la fermeture le focus revient sur le bouton qui l'a ouverte.
@Component({
  selector: 'app-confirm-dialog',
  templateUrl: './confirm-dialog.html',
  styleUrl: './confirm-dialog.css',
})
export class ConfirmDialog {
  protected readonly confirm = inject(ConfirmService);
  private readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');

  constructor() {
    // Après l'affichage (le texte et les boutons existent déjà, donc « autofocus » marche).
    afterRenderEffect(() => {
      const dialog = this.dialog().nativeElement;
      const asked = this.confirm.request() !== null;
      if (asked && !dialog.open) dialog.showModal();
      if (!asked && dialog.open) dialog.close();
    });
  }

  // Échap (ou toute fermeture par le navigateur) vaut « Annuler ».
  protected closed() {
    if (this.confirm.request()) this.confirm.answer(false);
  }
}
