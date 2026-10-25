import { HttpClient } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { Products } from './products/products';

// shortcut: une seule page pour l'instant, le routeur Angular arrive avec le 2e module (étape 3).
@Component({
  imports: [Products],
  selector: 'app-root',
  styleUrl: './app.css',
  templateUrl: './app.html',
})
export class App {
  protected readonly message = signal('Chargement…');

  constructor() {
    inject(HttpClient)
      .get<{ message: string }>('/api/hello')
      .subscribe({
        next: (res) => this.message.set(res.message),
        error: () => this.message.set('Le serveur ne répond pas.'),
      });
  }
}
