import { inject, Injectable, signal } from '@angular/core';
import { ConsolaApi } from './consola.api';

/**
 * Cuántas solicitudes del formulario siguen en "Nueva". Lo usa el número del menú; la pantalla de
 * Solicitudes lo corrige al momento cuando cambia un estado, sin esperar la siguiente consulta.
 */
@Injectable({ providedIn: 'root' })
export class SolicitudesNuevas {
  private readonly api = inject(ConsolaApi);
  readonly total = signal(0);

  async refrescar(): Promise<void> {
    try {
      this.total.set((await this.api.solicitudesNuevas()).nuevas);
    } catch {
      // Solo es el número del menú: si falla, se queda el último.
    }
  }
}
