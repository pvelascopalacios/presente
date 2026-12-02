import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { environment } from '../../../../environments/environment';
import { UiApiError } from '../../../core/api/api.models';
import { ContadorAuthService } from './contador-auth.service';

/** Pone el token del contador en /api/contador/**. Si responde 401, la sesión terminó: vuelve a entrar. */
export const contadorInterceptor: HttpInterceptorFn = (req, next) => {
  if (!req.url.startsWith(environment.apiUrl + '/api/contador/')) {
    return next(req);
  }
  const auth = inject(ContadorAuthService);
  const token = auth.token;
  const conToken = token ? req.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : req;
  return next(conToken).pipe(
    catchError((err: unknown) => {
      if (err instanceof UiApiError && err.status === 401) {
        void auth.salir();
        return throwError(() => new UiApiError(401, 'Tu sesión terminó. Vuelve a entrar.'));
      }
      return throwError(() => err);
    }),
  );
};
