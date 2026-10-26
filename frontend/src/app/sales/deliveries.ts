import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, inject, input, numberAttribute, signal } from '@angular/core';
import { FormArray, FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { saveFile } from '../download';
import { DELIVERY_LABEL, Deliveries, DeliveryNote, SalesService } from './sales.service';

// Quantité livrée : un nombre positif ou nul, 3 décimales au plus (comme les quantités du devis).
const QUANTITY = /^\d+(\.\d{1,3})?$/;

// Les livraisons d'une commande : ce qui reste à livrer, les bons de livraison déjà faits, et un formulaire pour en créer un.
@Component({
  selector: 'app-deliveries',
  imports: [DatePipe, ReactiveFormsModule, RouterLink],
  templateUrl: './deliveries.html',
  styleUrl: './sales.css',
})
export class DeliveriesPage implements OnInit {
  private readonly sales = inject(SalesService);

  // Livrer est un travail d'entrepôt : admin et magasinier (le serveur le vérifie aussi).
  protected readonly canDeliver = inject(AuthService).hasRole('ADMIN', 'MAGASINIER');
  protected readonly deliveryLabel = DELIVERY_LABEL;

  readonly id = input.required({ transform: numberAttribute });

  protected readonly data = signal<Deliveries | null>(null);
  // Une quantité par ligne de la commande, dans le même ordre que data().lines.
  protected readonly quantities = new FormArray<FormControl<string>>([]);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly saved = signal('');

  ngOnInit() {
    this.sales.deliveries(this.id()).subscribe({
      next: (d) => this.show(d),
      error: (e: HttpErrorResponse) => this.error.set(e.status === 404 ? 'Commande introuvable.' : 'Impossible de charger les livraisons.'),
    });
  }

  // Par défaut, on propose de livrer tout le reste : le cas le plus courant.
  private show(d: Deliveries) {
    this.data.set(d);
    this.quantities.clear();
    for (const line of d.lines) {
      this.quantities.push(
        new FormControl(line.remaining, {
          nonNullable: true,
          validators: [Validators.required, Validators.pattern(QUANTITY), Validators.max(Number(line.remaining))],
        }),
      );
    }
  }

  protected deliver() {
    const d = this.data();
    if (!d || this.busy()) return;
    if (this.quantities.invalid) {
      this.error.set('Chaque quantité est un nombre entre 0 et le reste à livrer.');
      return;
    }
    // Les lignes à 0 ne partent pas : on ne livre que ce qui est indiqué.
    const lines = d.lines
      .map((l, i) => ({ quoteLineId: l.quoteLineId, quantity: this.quantities.at(i).value }))
      .filter((l) => Number(l.quantity) > 0);
    if (!lines.length) {
      this.error.set('Indique au moins une quantité à livrer.');
      return;
    }
    this.busy.set(true);
    this.error.set('');
    this.saved.set('');
    this.sales.deliver(d.orderId, lines).subscribe({
      next: (updated) => {
        this.busy.set(false);
        const note = updated.notes[updated.notes.length - 1];
        this.saved.set(`Bon de livraison ${note.number} créé. Imprime-le pour la signature du client.`);
        this.show(updated);
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        this.error.set(e.error?.message ?? 'Livraison refusée par le serveur.');
      },
    });
  }

  protected downloadPdf(note: DeliveryNote) {
    this.sales.deliveryPdf(note.id).subscribe({
      next: (blob) => saveFile(blob, `${note.number}.pdf`),
      error: () => this.error.set('Impossible de télécharger le bon de livraison.'),
    });
  }
}
