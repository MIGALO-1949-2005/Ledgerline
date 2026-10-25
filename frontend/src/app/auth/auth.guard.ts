import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService, Role } from './auth.service';

// Pas connecté → page de connexion, en retenant où on voulait aller.
export const authGuard: CanActivateFn = (_route, state) =>
  inject(AuthService).user()
    ? true
    : inject(Router).createUrlTree(['/login'], { queryParams: { returnUrl: state.url } });

// Page réservée à certains rôles → les autres sont renvoyés à leur page d'accueil.
// (Confort seulement : le serveur refuse de toute façon avec 403.)
export function roleGuard(...roles: Role[]): CanActivateFn {
  return () => (inject(AuthService).hasRole(...roles) ? true : inject(Router).createUrlTree([homeFor(inject(AuthService))]));
}

// Page d'accueil selon le métier : chiffres pour l'admin et le commercial, stock pour le magasinier.
export function homeFor(auth: AuthService): string {
  return auth.hasRole('ADMIN', 'COMMERCIAL') ? '/dashboard' : '/stock';
}
