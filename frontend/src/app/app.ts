import { HttpClient } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService, Role } from './auth/auth.service';

@Component({
  imports: [RouterLink, RouterLinkActive, RouterOutlet],
  selector: 'app-root',
  styleUrl: './app.css',
  templateUrl: './app.html',
})
export class App {
  protected readonly auth = inject(AuthService);
  protected readonly message = signal('Chargement…');
  protected readonly roleLabels: Record<Role, string> = {
    ADMIN: 'Administrateur',
    COMMERCIAL: 'Commercial',
    MAGASINIER: 'Magasinier',
  };

  constructor() {
    inject(HttpClient)
      .get<{ message: string }>('/api/hello')
      .subscribe({
        next: (res) => this.message.set(res.message),
        error: () => this.message.set('Le serveur ne répond pas.'),
      });
  }
}
