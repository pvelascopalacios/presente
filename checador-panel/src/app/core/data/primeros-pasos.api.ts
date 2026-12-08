import { inject, Injectable } from '@angular/core';
import { ApiHttpService } from '../api/api-http.service';

export type ClavePaso = 'EMPRESA' | 'SUCURSAL' | 'TURNO' | 'EMPLEADOS' | 'EQUIPO' | 'ACUERDO';

export interface PasoInicial {
  clave: ClavePaso;
  completo: boolean;
  /** Cuántos hay (turnos, empleados, equipos…). */
  cantidad: number;
}

export interface PrimerosPasos {
  completos: number;
  total: number;
  pasos: PasoInicial[];
}

export const PASOS_INICIALES: ReadonlyArray<{ clave: ClavePaso; titulo: string; siguiente: string }> = [
  { clave: 'EMPRESA', titulo: 'Datos de la empresa', siguiente: 'revisar los datos de la empresa' },
  { clave: 'SUCURSAL', titulo: 'Sucursal', siguiente: 'poner la dirección de la sucursal' },
  { clave: 'TURNO', titulo: 'Turno', siguiente: 'crear el primer turno' },
  { clave: 'EMPLEADOS', titulo: 'Empleados', siguiente: 'agregar a tus empleados' },
  { clave: 'EQUIPO', titulo: 'Tablet o celular', siguiente: 'vincular la tablet de la entrada' },
  { clave: 'ACUERDO', titulo: 'Acuerdo y aviso', siguiente: 'publicar el acuerdo y el aviso de privacidad' },
];

/** Guía de primeros pasos: el avance lo calcula el servidor; la bienvenida y la barra oculta se recuerdan en el navegador. */
@Injectable({ providedIn: 'root' })
export class PrimerosPasosApi {
  private readonly api = inject(ApiHttpService);

  estado(): Promise<PrimerosPasos> {
    return this.api.get('/api/primeros-pasos');
  }

  bienvenidaVista(empresaId: number | null | undefined): boolean {
    return leer(`presente.guia.bienvenida.${empresaId ?? 0}`) === '1';
  }

  marcarBienvenida(empresaId: number | null | undefined): void {
    escribir(`presente.guia.bienvenida.${empresaId ?? 0}`, '1');
  }

  barraOculta(empresaId: number | null | undefined): boolean {
    return leer(`presente.guia.oculta.${empresaId ?? 0}`) === '1';
  }

  ocultarBarra(empresaId: number | null | undefined, oculta: boolean): void {
    escribir(`presente.guia.oculta.${empresaId ?? 0}`, oculta ? '1' : '0');
  }
}

function leer(clave: string): string | null {
  try {
    return localStorage.getItem(clave);
  } catch {
    return null;
  }
}

function escribir(clave: string, valor: string): void {
  try {
    localStorage.setItem(clave, valor);
  } catch {
    // sin almacenamiento: la bienvenida se volverá a mostrar, nada más
  }
}
