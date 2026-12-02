import { Injectable, signal } from '@angular/core';

export type TemaConsola = 'claro' | 'oscuro';

const LLAVE = 'checador.consola.tema';

/** Modo claro u oscuro de la consola; se recuerda en este navegador. Si nunca se eligió, sigue al sistema. */
@Injectable({ providedIn: 'root' })
export class ConsolaTemaService {
  readonly tema = signal<TemaConsola>(inicial());

  alternar(): void {
    const t: TemaConsola = this.tema() === 'oscuro' ? 'claro' : 'oscuro';
    this.tema.set(t);
    try {
      localStorage.setItem(LLAVE, t);
    } catch {
      // Sin almacenamiento (modo privado estricto): dura lo que dure la pestaña.
    }
  }
}

function inicial(): TemaConsola {
  try {
    const t = localStorage.getItem(LLAVE);
    if (t === 'claro' || t === 'oscuro') {
      return t;
    }
  } catch {
    // ignorado
  }
  return typeof window !== 'undefined' && window.matchMedia?.('(prefers-color-scheme: dark)').matches ? 'oscuro' : 'claro';
}
