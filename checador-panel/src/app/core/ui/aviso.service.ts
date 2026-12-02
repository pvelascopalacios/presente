import { Injectable, signal } from '@angular/core';
import { UiApiError } from '../api/api.models';

export interface Aviso {
  id: number;
  tipo: 'ok' | 'error' | 'info';
  texto: string;
}

/** Avisos breves (esquina inferior). El shell los dibuja; cualquier pantalla los publica. */
@Injectable({ providedIn: 'root' })
export class AvisoService {
  private siguiente = 1;
  readonly avisos = signal<Aviso[]>([]);

  ok(texto: string): void {
    this.mostrar('ok', texto);
  }

  info(texto: string): void {
    this.mostrar('info', texto);
  }

  error(err: unknown): void {
    const texto = err instanceof UiApiError ? err.message : 'Algo salió mal. Intenta de nuevo.';
    if (!(err instanceof UiApiError)) {
      console.error(err);
    }
    this.mostrar('error', texto, 7000);
  }

  cerrar(id: number): void {
    this.avisos.update((l) => l.filter((a) => a.id !== id));
  }

  private mostrar(tipo: Aviso['tipo'], texto: string, ms = 4500): void {
    const id = this.siguiente++;
    this.avisos.update((l) => [...l.slice(-3), { id, tipo, texto }]);
    setTimeout(() => this.cerrar(id), ms);
  }
}
