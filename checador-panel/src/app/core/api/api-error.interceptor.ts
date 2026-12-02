import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { catchError, from, switchMap, throwError } from 'rxjs';
import { UiApiError } from './api.models';

/**
 * Convierte cualquier error HTTP en UiApiError con el mensaje del backend (ApiResponse.messages[0])
 * y los errores por campo. Las descargas (blob) traen el JSON del error dentro del blob: se lee aquí.
 */
export const apiErrorInterceptor: HttpInterceptorFn = (req, next) =>
  next(req).pipe(
    catchError((err: unknown) => {
      if (!(err instanceof HttpErrorResponse)) {
        return throwError(() => err);
      }
      if (err.error instanceof Blob) {
        return from(err.error.text()).pipe(switchMap((texto) => throwError(() => normalizar(err, intentarJson(texto)))));
      }
      return throwError(() => normalizar(err, err.error));
    }),
  );

function intentarJson(texto: string): unknown {
  try {
    return JSON.parse(texto);
  } catch {
    return null;
  }
}

function normalizar(err: HttpErrorResponse, cuerpo: unknown): UiApiError {
  if (err.status === 0) {
    return new UiApiError(0, 'No hay conexión con el servidor. Revisa tu internet o que la API esté encendida.');
  }
  const c = (cuerpo ?? {}) as { messages?: string[]; errors?: Record<string, string> };
  const mensaje =
    c.messages?.[0] ??
    (err.status === 403
      ? 'No tienes permiso para esta acción.'
      : err.status >= 500
        ? 'Ocurrió un error en el servidor. Intenta de nuevo.'
        : `Error ${err.status}`);
  return new UiApiError(err.status, mensaje, c.errors ?? {});
}
