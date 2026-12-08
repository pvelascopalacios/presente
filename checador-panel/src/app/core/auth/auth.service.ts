import { Permiso, PERMISOS_CONTADOR } from './permisos';
import { HttpBackend, HttpClient } from '@angular/common/http';
import { computed, inject, Injectable, signal } from '@angular/core';
import { Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { environment } from '../../../environments/environment';
import { ApiResponse, UiApiError } from '../api/api.models';
import { Rol, Sesion, UsuarioSesion } from './auth.models';

const LLAVE_RENOVACION = 'checador.refresh';
const LLAVE_USUARIO = 'checador.usuario';

/**
 * Sesión del panel. El token de acceso vive solo en memoria; el de renovación en localStorage
 * para sobrevivir a recargas. Los refresh usan HttpBackend (sin interceptores) para no entrar en bucle.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly router = inject(Router);
  private readonly http = new HttpClient(inject(HttpBackend));
  private readonly base = environment.apiUrl;

  private readonly token = signal<string | null>(null);
  readonly usuario = signal<UsuarioSesion | null>(leerUsuario());
  readonly rol = computed<Rol | null>(() => this.usuario()?.rol ?? null);
  readonly esRh = computed(() => this.rol() === 'ADMIN_RH');
  readonly esContador = computed(() => this.rol() === 'CONTADOR');
  /** Puede corregir horas directo (RH o el contador de la empresa). */
  readonly corrigeDirecto = computed(() => this.rol() === 'ADMIN_RH' || this.rol() === 'CONTADOR');
  readonly debeCambiarPassword = computed(() => this.usuario()?.debeCambiarPassword === true);
  private readonly permisosSet = computed(() => new Set<Permiso>(this.usuario()?.permisos ?? []));

  /** El administrador puede todo; el contador, lo de nómina; el usuario con permisos, lo que RH le dio. */
  puede(p: Permiso): boolean {
    switch (this.rol()) {
      case 'ADMIN_RH':
        return true;
      case 'CONTADOR':
        return PERMISOS_CONTADOR.includes(p);
      case 'JEFE_AREA':
        return this.permisosSet().has(p);
      default:
        return false;
    }
  }

  /** La primera pantalla a la que puede entrar (para la ruta vacía y cuando no tiene permiso). */
  inicio(): string {
    if (this.esContador()) {
      return 'checadas';
    }
    if (this.puede('CHECADAS_VER')) {
      return 'en-vivo';
    }
    if (this.puede('INCIDENCIAS_VER')) {
      return 'incidencias';
    }
    if (this.puede('EMPLEADOS_VER')) {
      return 'empleados';
    }
    if (this.puede('REPORTES_VER')) {
      return 'reportes';
    }
    return this.puede('TABLETS_ADMIN') ? 'tablets' : 'sin-permisos';
  }

  private renovando: Promise<boolean> | null = null;

  get accessToken(): string | null {
    return this.token();
  }

  /** @param clave subdominio de la empresa; si viene, el servidor exige que el usuario sea de esa empresa. */
  async entrar(correo: string, password: string, clave: string | null = null): Promise<void> {
    try {
      const r = await firstValueFrom(
        this.http.post<ApiResponse<Sesion>>(`${this.base}/api/auth/login`, { correo, password, clave: clave ?? '' }),
      );
      this.guardar(r.data!);
    } catch (e) {
      throw aUiError(e);
    }
  }

  /**
   * Cambia la contraseña propia. El servidor cierra las demás sesiones y devuelve una nueva
   * (ya sin la marca de contraseña temporal), que reemplaza a la actual.
   */
  async cambiarPassword(actual: string, nueva: string): Promise<string> {
    if (!(await this.asegurarSesion())) {
      throw new UiApiError(401, 'Tu sesión expiró. Inicia sesión de nuevo.');
    }
    try {
      const r = await firstValueFrom(
        this.http.post<ApiResponse<Sesion>>(
          `${this.base}/api/auth/password`,
          { actual, nueva },
          { headers: { Authorization: `Bearer ${this.token()}` } },
        ),
      );
      this.guardar(r.data!);
      return r.messages?.[0] ?? 'Contraseña actualizada.';
    } catch (e) {
      throw aUiError(e, 'No se pudo cambiar la contraseña.');
    }
  }

  /** Adopta una sesión del panel que emitió otro flujo (el contador al entrar a una empresa). */
  usarSesion(s: Sesion): void {
    this.guardar(s);
  }

  /** Para el guard: si hay token de renovación y no hay acceso (p. ej. tras recargar), renueva. */
  async asegurarSesion(): Promise<boolean> {
    if (this.token()) {
      return true;
    }
    if (!localStorage.getItem(LLAVE_RENOVACION)) {
      return false;
    }
    return this.renovar();
  }

  /** Renueva una sola vez aunque varias peticiones fallen con 401 al mismo tiempo. */
  renovar(): Promise<boolean> {
    if (!this.renovando) {
      this.renovando = this.hacerRenovacion().finally(() => (this.renovando = null));
    }
    return this.renovando;
  }

  /** @param destino a dónde ir después; el contador regresa a su lista de clientes. */
  async salir(llamarServidor = true, destino?: string): Promise<void> {
    const ir = destino ?? (this.esContador() ? '/contador' : '/login');
    const refresh = localStorage.getItem(LLAVE_RENOVACION);
    if (llamarServidor && refresh) {
      try {
        await firstValueFrom(this.http.post(`${this.base}/api/auth/logout`, { refreshToken: refresh }));
      } catch {
        // Si falla, la sesión del servidor vence sola; localmente se cierra igual.
      }
    }
    this.limpiar();
    await this.router.navigate([ir]);
  }

  /** Cierra la sesión actual sin navegar (al cambiar de empresa el contador). */
  async soltar(): Promise<void> {
    const refresh = localStorage.getItem(LLAVE_RENOVACION);
    if (refresh) {
      try {
        await firstValueFrom(this.http.post(`${this.base}/api/auth/logout`, { refreshToken: refresh }));
      } catch {
        // Vence sola.
      }
    }
    this.limpiar();
  }

  private async hacerRenovacion(): Promise<boolean> {
    const refresh = localStorage.getItem(LLAVE_RENOVACION);
    if (!refresh) {
      return false;
    }
    try {
      const r = await firstValueFrom(
        this.http.post<ApiResponse<Sesion>>(`${this.base}/api/auth/refresh`, { refreshToken: refresh }),
      );
      this.guardar(r.data!);
      return true;
    } catch {
      this.limpiar();
      return false;
    }
  }

  private guardar(s: Sesion): void {
    this.token.set(s.accessToken);
    this.usuario.set(s.usuario);
    localStorage.setItem(LLAVE_RENOVACION, s.refreshToken);
    localStorage.setItem(LLAVE_USUARIO, JSON.stringify(s.usuario));
  }

  private limpiar(): void {
    this.token.set(null);
    this.usuario.set(null);
    localStorage.removeItem(LLAVE_RENOVACION);
    localStorage.removeItem(LLAVE_USUARIO);
  }
}

function leerUsuario(): UsuarioSesion | null {
  try {
    const s = localStorage.getItem(LLAVE_USUARIO);
    return s ? (JSON.parse(s) as UsuarioSesion) : null;
  } catch {
    return null;
  }
}

/** Errores del login (que no pasa por los interceptores) con el mismo formato que el resto. */
function aUiError(e: unknown, porOmision = 'No se pudo iniciar sesión.'): UiApiError {
  const err = e as { status?: number; error?: { messages?: string[]; errors?: Record<string, string> } };
  if (!err.status) {
    return new UiApiError(0, 'No hay conexión con el servidor. Revisa que la API esté encendida.');
  }
  return new UiApiError(err.status, err.error?.messages?.[0] ?? porOmision, err.error?.errors ?? {});
}
