import { registerLocaleData } from '@angular/common';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import localeEsMx from '@angular/common/locales/es-MX';
import {
  ApplicationConfig,
  LOCALE_ID,
  provideBrowserGlobalErrorListeners,
  provideZonelessChangeDetection,
} from '@angular/core';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import { routes } from './app.routes';
import { apiErrorInterceptor } from './core/api/api-error.interceptor';
import { authInterceptor } from './core/auth/auth.interceptor';
import { contadorInterceptor } from './features/contador/nucleo/contador.interceptor';
import { consolaInterceptor } from './features/consola/nucleo/consola.interceptor';

registerLocaleData(localeEsMx);

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    // Sin Zone.js: la pantalla se actualiza con signals (todo el panel está hecho con ellos).
    provideZonelessChangeDetection(),
    provideRouter(routes, withComponentInputBinding()),
    // Orden: los de sesión ven el error ya normalizado (UiApiError) para decidir si renuevan o cierran.
    // consolaInterceptor solo actúa en /api/consola/**; authInterceptor en el resto de /api/**.
    provideHttpClient(withInterceptors([consolaInterceptor, contadorInterceptor, authInterceptor, apiErrorInterceptor])),
    { provide: LOCALE_ID, useValue: 'es-MX' },
  ],
};
