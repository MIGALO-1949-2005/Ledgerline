import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { AuthService } from './auth.service';

// Passe sur chaque requête HTTP : ajoute le jeton pour notre API, et déconnecte si le serveur répond 401.
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const auth = inject(AuthService);
  const token = auth.token();
  const isApi = req.url.startsWith('/api/');
  const request = token && isApi ? req.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : req;

  return next(request).pipe(
    catchError((e: unknown) => {
      // 401 sur la page de connexion = mauvais mot de passe, pas une session expirée.
      if (e instanceof HttpErrorResponse && e.status === 401 && isApi && req.url !== '/api/auth/login') {
        auth.logout();
      }
      return throwError(() => e);
    }),
  );
};
