import { HttpBackend, HttpClient } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { environment } from '../../../environments/environment';
import { ApiResponse } from '../api/api.models';

export interface EmpresaPublica {
  clave: string;
  nombre: string;
  activo: boolean;
  /** Pausada por falta de pago: el panel no abre, pero las tablets siguen checando. */
  pausaPorPago?: boolean;
}

/**
 * - sin-clave: se entra desde una dirección sin subdominio de empresa (local o dominio principal).
 * - ok / pausada: la empresa existe; pausada = suspendida desde la consola.
 * - no-existe: el subdominio no corresponde a ninguna empresa.
 */
export type EstadoEmpresa = 'cargando' | 'sin-clave' | 'ok' | 'pausada' | 'no-existe' | 'sin-conexion';

const LLAVE = 'checador.empresa';
/** Subdominios que no son de empresas. */
const RESERVADOS = new Set(['www', 'consola', 'contadores', 'api', 'app', 'admin', 'panel']);
const PATRON = /^[a-z0-9][a-z0-9-]{1,39}$/;

/** Saca la clave de la empresa del subdominio: constructora-mixteca.midominio.com → "constructora-mixteca". */
export function claveDesdeHost(host: string, dominioBase: string): string | null {
  const h = host.toLowerCase();
  const base = dominioBase.toLowerCase();
  if (!base || !h.endsWith('.' + base)) {
    return null;
  }
  const sub = h.slice(0, -(base.length + 1));
  if (sub.includes('.') || RESERVADOS.has(sub) || !PATRON.test(sub)) {
    return null;
  }
  return sub;
}

/** Empresa de la dirección actual (subdominio, o ?empresa= en desarrollo). Se resuelve una vez por pestaña. */
@Injectable({ providedIn: 'root' })
export class EmpresaActualService {
  private readonly http = new HttpClient(inject(HttpBackend));

  readonly clave = signal<string | null>(this.detectarClave());
  readonly estado = signal<EstadoEmpresa>('cargando');
  readonly empresa = signal<EmpresaPublica | null>(null);
  private cargada: Promise<void> | null = null;

  /** true si esta dirección es la de la consola (consola.midominio.com). */
  /** contadores.<dominio>: entrada de contadores externos. */
  static esHostContadores(): boolean {
    const base = environment.dominioBase.toLowerCase();
    return !!base && location.hostname.toLowerCase() === 'contadores.' + base;
  }

  static esHostConsola(): boolean {
    const base = environment.dominioBase.toLowerCase();
    return !!base && location.hostname.toLowerCase() === 'consola.' + base;
  }

  cargar(): Promise<void> {
    if (!this.cargada) {
      this.cargada = this.resolver();
    }
    return this.cargada;
  }

  reintentar(): Promise<void> {
    this.cargada = null;
    this.estado.set('cargando');
    return this.cargar();
  }

  private async resolver(): Promise<void> {
    const clave = this.clave();
    if (!clave) {
      this.estado.set('sin-clave');
      return;
    }
    try {
      const r = await firstValueFrom(
        this.http.get<ApiResponse<EmpresaPublica>>(`${environment.apiUrl}/api/publico/empresa`, { params: { clave } }),
      );
      this.empresa.set(r.data ?? null);
      this.estado.set(r.data?.activo ? 'ok' : 'pausada');
    } catch (e) {
      const status = (e as { status?: number }).status ?? 0;
      this.estado.set(status === 404 ? 'no-existe' : status === 0 ? 'sin-conexion' : 'sin-clave');
    }
  }

  private detectarClave(): string | null {
    const delHost = claveDesdeHost(location.hostname, environment.dominioBase);
    if (delHost) {
      return delHost;
    }
    if (environment.production) {
      return null;
    }
    // Solo en desarrollo: ?empresa=<clave>, recordada en la pestaña.
    const param = new URLSearchParams(location.search).get('empresa')?.trim().toLowerCase();
    if (param && PATRON.test(param)) {
      sessionStorage.setItem(LLAVE, param);
      return param;
    }
    return sessionStorage.getItem(LLAVE);
  }
}
