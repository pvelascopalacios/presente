import { inject, Injectable } from '@angular/core';
import { ApiHttpService } from '../api/api-http.service';
import { ApiResponse } from '../api/api.models';

export type PlanCuenta = 'BASICO' | 'NEGOCIO' | 'PYME' | 'EMPRESA';

/** Plan, prueba gratis e inicio de operación de la empresa (GET /api/empresa/cuenta, solo RH). */
export interface CuentaEmpresa {
  plan: PlanCuenta | null;
  /** Al mes, sin IVA. */
  mensualidad: number | null;
  /** Último día de la prueba gratis (ISO); null = no está en prueba. */
  pruebaHasta: string | null;
  proximoCobro: string | null;
  /** Desde este día se cuentan faltas y horas (ISO); null = desde siempre. */
  inicioOperacion: string | null;
}

export const PLAN_NOMBRE: Record<PlanCuenta, string> = {
  BASICO: 'Básico',
  NEGOCIO: 'Negocio',
  PYME: 'Pyme',
  EMPRESA: 'Empresa',
};

export const CORREO_SOPORTE = 'soporte@presentechecador.mx';

/** Días de hoy a una fecha ISO (negativo si ya pasó). */
export function diasHasta(iso: string): number {
  const [a, m, d] = iso.slice(0, 10).split('-').map(Number);
  const hoy = new Date();
  const h = new Date(hoy.getFullYear(), hoy.getMonth(), hoy.getDate());
  return Math.round((new Date(a, m - 1, d).getTime() - h.getTime()) / 86_400_000);
}

@Injectable({ providedIn: 'root' })
export class CuentaApi {
  private readonly api = inject(ApiHttpService);

  cuenta(): Promise<CuentaEmpresa> {
    return this.api.get('/api/empresa/cuenta');
  }

  cambiarInicio(fecha: string | null): Promise<ApiResponse<CuentaEmpresa>> {
    return this.api.putRaw('/api/empresa/inicio-operacion', { fecha });
  }
}
