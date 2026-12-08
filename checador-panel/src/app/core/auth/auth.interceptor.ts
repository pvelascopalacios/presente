import { HttpInterceptorFn, HttpRequest } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, from, switchMap, throwError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { UiApiError } from '../api/api.models';
import { AuthService } from './auth.service';

/**
 * Agrega el token de acceso a las peticiones de la API. Si una responde 401 (token vencido),
 * renueva la sesión una vez y repite la petición; si no se puede, manda al login.
 */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const auth = inject(AuthService);
  // La consola, el contador (fuera de una empresa) y el portal del empleado llevan su propio token.
  if (
    !req.url.startsWith(environment.apiUrl + '/api/') ||
    req.url.startsWith(environment.apiUrl + '/api/consola/') ||
    req.url.startsWith(environment.apiUrl + '/api/contador/') ||
    req.url.startsWith(environment.apiUrl + '/api/portal/')
  ) {
    return next(req);
  }
  const conToken = (r: HttpRequest<unknown>) => {
    const t = auth.accessToken;
    return t ? r.clone({ setHeaders: { Authorization: `Bearer ${t}` } }) : r;
  };

  return next(conToken(req)).pipe(
    catchError((err: unknown) => {
      if (!(err instanceof UiApiError) || err.status !== 401) {
        return throwError(() => err);
      }
      return from(auth.renovar()).pipe(
        switchMap((ok) => {
          if (!ok) {
            void auth.salir(false);
            return throwError(() => new UiApiError(401, 'Tu sesión terminó. Vuelve a entrar.'));
          }
          return next(conToken(req));
        }),
      );
    }),
  );
};
