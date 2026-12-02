import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { environment } from '../../../../environments/environment';
import { UiApiError } from '../../../core/api/api.models';
import { ConsolaAuthService } from './consola-auth.service';

/** Pone el token de la consola en /api/consola/**. Si el servidor responde 401, la sesión terminó: vuelve a entrar. */
export const consolaInterceptor: HttpInterceptorFn = (req, next) => {
  if (!req.url.startsWith(environment.apiUrl + '/api/consola/')) {
    return next(req);
  }
  const auth = inject(ConsolaAuthService);
  const token = auth.token;
  const conToken = token ? req.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : req;
  return next(conToken).pipe(
    catchError((err: unknown) => {
      if (err instanceof UiApiError && err.status === 401) {
        void auth.salir();
        return throwError(() => new UiApiError(401, 'Tu sesión de la consola terminó. Vuelve a entrar.'));
      }
      return throwError(() => err);
    }),
  );
};
