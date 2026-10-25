import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { tap } from 'rxjs';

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

interface Session {
  token: string;
  user: User;
}

const KEY = 'ledgerline.session';

// shortcut: jeton en sessionStorage (effacé à la fermeture de l'onglet) ; lisible par un script piraté (XSS).
// Pour une vraie mise en ligne : cookie HttpOnly posé par le serveur.
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  private readonly session = signal<Session | null>(readSession());

  readonly user = computed(() => this.session()?.user ?? null);
  readonly token = computed(() => this.session()?.token ?? null);

  login(email: string, password: string) {
    return this.http.post<Session>('/api/auth/login', { email, password }).pipe(
      tap((s) => {
        try {
          sessionStorage.setItem(KEY, JSON.stringify(s));
        } catch {
          // Stockage bloqué : la session reste en mémoire jusqu'au rechargement.
        }
        this.session.set(s);
      }),
    );
  }

  logout() {
    try {
      sessionStorage.removeItem(KEY);
    } catch {
      // Rien à effacer.
    }
    this.session.set(null);
    this.router.navigate(['/login']);
  }

  // Pour l'affichage seulement : c'est le serveur qui applique vraiment les droits.
  hasRole(...roles: Role[]) {
    const role = this.user()?.role;
    return !!role && roles.includes(role);
  }
}

function readSession(): Session | null {
  try {
    const s = JSON.parse(sessionStorage.getItem(KEY) ?? 'null') as Session | null;
    return s && !isExpired(s.token) ? s : null;
  } catch {
    return null;
  }
}

// Le milieu du JWT est du JSON en base64url : on y lit la date d'expiration (exp, en secondes).
export function isExpired(token: string): boolean {
  try {
    const payload = JSON.parse(atob(token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')));
    return typeof payload.exp !== 'number' || payload.exp * 1000 <= Date.now();
  } catch {
    return true;
  }
}
