import { HttpClient, HttpHeaders, HttpParams } from '@angular/common/http';
import { computed, inject, Injectable, signal } from '@angular/core';
import { Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { environment } from '../../../environments/environment';
import { ApiResponse, UiApiError } from '../api/api.models';
import { EmpresaActualService } from '../empresa/empresa-actual.service';
import {
  PortalInvitacion,
  PortalResumen,
  PortalSemana,
  PortalSesion,
  PortalSolicitud,
  PortalTipo,
  PortalVacaciones,
} from './portal.models';

const CLAVE_SESION = 'presente.portal.sesion';
const CLAVE_EMPRESA = 'presente.portal.empresa';

/**
 * Portal del empleado: su sesión (aparte de la del panel) y las llamadas a /api/portal.
 * La sesión dura lo que diga el servidor; al vencer, se vuelve a entrar.
 */
@Injectable({ providedIn: 'root' })
export class PortalService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  private readonly empresaActual = inject(EmpresaActualService);
  private readonly base = environment.apiUrl + '/api/portal';

  readonly sesion = signal<PortalSesion | null>(leerSesion());
  readonly empleado = computed(() => this.sesion()?.empleado ?? null);

  /** Clave de la empresa: del subdominio; en desarrollo, de ?c= o ?empresa= (se recuerda en esta pestaña). */
  clave(): string | null {
    const q = new URLSearchParams(location.search);
    const deLiga = q.get('c') ?? q.get('empresa');
    if (deLiga) {
      guardar(CLAVE_EMPRESA, deLiga.toLowerCase());
      return deLiga.toLowerCase();
    }
    return this.empresaActual.clave() ?? leer(CLAVE_EMPRESA);
  }

  haySesion(): boolean {
    const s = this.sesion();
    if (!s) {
      return false;
    }
    if (new Date(s.expiraEn).getTime() <= Date.now()) {
      this.salir(false);
      return false;
    }
    return true;
  }

  // ---------------------------------------------------------------- entrar

  async entrar(numero: string, password: string): Promise<void> {
    const clave = this.requerirClave();
    const r = await firstValueFrom(this.http.post<ApiResponse<PortalSesion>>(`${this.base}/auth/login`, { clave, numero, password }));
    this.fijar(r.data!);
  }

  async verInvitacion(token: string): Promise<PortalInvitacion> {
    const clave = this.requerirClave();
    const r = await firstValueFrom(this.http.post<ApiResponse<PortalInvitacion>>(`${this.base}/auth/invitacion`, { clave, token }));
    return r.data!;
  }

  async activar(token: string, password: string): Promise<void> {
    const clave = this.requerirClave();
    const r = await firstValueFrom(this.http.post<ApiResponse<PortalSesion>>(`${this.base}/auth/activar`, { clave, token, password }));
    this.fijar(r.data!);
  }

  salir(irAEntrar = true): void {
    this.sesion.set(null);
    borrar(CLAVE_SESION);
    if (irAEntrar) {
      void this.router.navigate(['/mi/entrar']);
    }
  }

  private requerirClave(): string {
    const c = this.clave();
    if (!c) {
      throw new UiApiError(400, 'Entra desde la dirección de tu empresa (por ejemplo, tuempresa.presentechecador.com/mi).');
    }
    return c;
  }

  private fijar(s: PortalSesion): void {
    this.sesion.set(s);
    guardar(CLAVE_SESION, JSON.stringify(s));
  }

  // ---------------------------------------------------------------- consultar y pedir

  resumen(): Promise<PortalResumen> {
    return this.get('/mi/resumen');
  }

  dias(desde: string, hasta: string): Promise<PortalSemana> {
    return this.get('/mi/dias', new HttpParams().set('desde', desde).set('hasta', hasta));
  }

  vacaciones(): Promise<PortalVacaciones> {
    return this.get('/mi/vacaciones');
  }

  solicitudes(): Promise<PortalSolicitud[]> {
    return this.get('/mi/solicitudes');
  }

  tipos(): Promise<PortalTipo[]> {
    return this.get('/mi/tipos');
  }

  diasLaborables(desde: string, hasta: string): Promise<number> {
    return this.get('/mi/dias-laborables', new HttpParams().set('desde', desde).set('hasta', hasta));
  }

  pedir(body: { tipoIncidenciaId: number; fechaInicio: string; fechaFin: string; folio: string | null; comentario: string | null }):
    Promise<ApiResponse<PortalSolicitud>> {
    return this.post('/mi/solicitudes', body);
  }

  cancelar(id: number): Promise<ApiResponse<PortalSolicitud>> {
    return this.post(`/mi/solicitudes/${id}/cancelar`, {});
  }

  aclarar(fecha: string, mensaje: string): Promise<ApiResponse<PortalSolicitud>> {
    return this.post('/mi/aclaraciones', { fecha, mensaje });
  }

  private headers(): HttpHeaders {
    return new HttpHeaders({ Authorization: `Bearer ${this.sesion()?.token ?? ''}` });
  }

  private async get<T>(url: string, params?: HttpParams): Promise<T> {
    try {
      const r = await firstValueFrom(this.http.get<ApiResponse<T>>(this.base + url, { headers: this.headers(), params }));
      return r.data as T;
    } catch (e) {
      throw this.revisar(e);
    }
  }

  private async post<T>(url: string, body: unknown): Promise<ApiResponse<T>> {
    try {
      return await firstValueFrom(this.http.post<ApiResponse<T>>(this.base + url, body, { headers: this.headers() }));
    } catch (e) {
      throw this.revisar(e);
    }
  }

  /** Sesión vencida o acceso quitado: de vuelta a entrar. */
  private revisar(e: unknown): unknown {
    if (e instanceof UiApiError && e.status === 401) {
      this.salir(true);
    }
    return e;
  }
}

function leerSesion(): PortalSesion | null {
  const t = leer(CLAVE_SESION);
  if (!t) {
    return null;
  }
  try {
    const s = JSON.parse(t) as PortalSesion;
    return new Date(s.expiraEn).getTime() > Date.now() ? s : null;
  } catch {
    return null;
  }
}

function leer(clave: string): string | null {
  try {
    return localStorage.getItem(clave);
  } catch {
    return null;
  }
}

function guardar(clave: string, valor: string): void {
  try {
    localStorage.setItem(clave, valor);
  } catch {
    // sin almacenamiento: la sesión dura lo que la pestaña
  }
}

function borrar(clave: string): void {
  try {
    localStorage.removeItem(clave);
  } catch {
    // nada que borrar
  }
}
