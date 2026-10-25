import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { AuthService } from './auth.service';

// Plus besoin d'ajouter le jeton : le navigateur envoie tout seul le cookie HttpOnly avec chaque appel à /api.
// (Et l'en-tête CSRF X-XSRF-TOKEN est ajouté par HttpClient lui-même, voir app.config.ts.)
// Il reste un rôle : si le serveur répond 401 (cookie expiré), revenir à la page de connexion.
const NO_REDIRECT = ['/api/auth/login', '/api/auth/logout'];

export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const auth = inject(AuthService);
  return next(req).pipe(
    catchError((e: unknown) => {
      // 401 sur la connexion = mauvais mot de passe, pas une session expirée.
      if (e instanceof HttpErrorResponse && e.status === 401 && req.url.startsWith('/api/') && !NO_REDIRECT.includes(req.url)) {
        auth.forget();
      }
      return throwError(() => e);
    }),
  );
};
