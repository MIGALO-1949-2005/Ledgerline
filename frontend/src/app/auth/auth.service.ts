import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { map, tap } from 'rxjs';

export type Role = 'ADMIN' | 'COMMERCIAL' | 'MAGASINIER';

export const ROLE_LABEL: Record<Role, string> = {
  ADMIN: 'Administrateur',
  COMMERCIAL: 'Commercial',
  MAGASINIER: 'Magasinier',
};

export interface User {
  id: number;
  name: string;
  email: string;
  role: Role;
}

const KEY = 'ledgerline.session';

// Le jeton de connexion est dans un cookie HttpOnly posé par le serveur : ce code ne le voit JAMAIS.
// On garde seulement l'utilisateur (nom, rôle) pour l'affichage. Ce n'est pas un secret :
// le vrai contrôle des droits est fait par le serveur, avec le cookie.
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  private readonly current = signal<User | null>(readUser());

  readonly user = this.current.asReadonly();
  readonly loggedIn = computed(() => this.current() !== null);

  login(email: string, password: string) {
    return this.http.post<{ user: User }>('/api/auth/login', { email, password }).pipe(
      map((response) => response.user),
      tap((user) => {
        try {
          sessionStorage.setItem(KEY, JSON.stringify(user));
        } catch {
          // Stockage bloqué : l'utilisateur reste en mémoire jusqu'au rechargement.
        }
        this.current.set(user);
      }),
    );
  }

  // L'ancien mot de passe est redemandé par le serveur (une mauvaise saisie répond 400, pas 401 : on reste connecté).
  changePassword(currentPassword: string, newPassword: string) {
    return this.http.post<void>('/api/auth/password', { currentPassword, newPassword });
  }

  // Seul le serveur peut effacer un cookie HttpOnly : on le lui demande, puis on oublie l'utilisateur ici,
  // même si le serveur ne répond pas (on ne reste jamais « à moitié connecté » à l'écran).
  logout() {
    this.http.post('/api/auth/logout', null).subscribe({ error: () => {} });
    this.forget();
  }

  // Le serveur a répondu 401 (cookie expiré ou absent) : on revient à la page de connexion.
  forget() {
    try {
      sessionStorage.removeItem(KEY);
    } catch {
      // Rien à effacer.
    }
    this.current.set(null);
    this.router.navigate(['/login']);
  }

  // Pour l'affichage seulement : c'est le serveur qui applique vraiment les droits.
  hasRole(...roles: Role[]) {
    const role = this.current()?.role;
    return !!role && roles.includes(role);
  }
}

function readUser(): User | null {
  try {
    const user = JSON.parse(sessionStorage.getItem(KEY) ?? 'null') as User | null;
    return user && typeof user.role === 'string' ? user : null;
  } catch {
    return null;
  }
}
