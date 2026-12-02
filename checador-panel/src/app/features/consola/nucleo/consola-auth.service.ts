import { HttpBackend, HttpClient } from '@angular/common/http';
import { computed, inject, Injectable, signal } from '@angular/core';
import { Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { environment } from '../../../../environments/environment';
import { ApiResponse, UiApiError } from '../../../core/api/api.models';
import { AdminConsola, PermisoConsola, SesionConsola } from './consola.models';

const LLAVE = 'checador.consola.sesion';

interface Guardada {
  token: string;
  expira: number;
  admin: AdminConsola;
}

/**
 * Sesión de la consola, aparte de la del panel. Se guarda en sessionStorage: se cierra al cerrar la pestaña
 * y no hay token de renovación (al vencer, se vuelve a entrar).
 */
@Injectable({ providedIn: 'root' })
export class ConsolaAuthService {
  private readonly router = inject(Router);
  private readonly http = new HttpClient(inject(HttpBackend));
  private readonly base = environment.apiUrl;

  private readonly sesion = signal<Guardada | null>(leer());
  readonly admin = computed(() => this.sesion()?.admin ?? null);

  get token(): string | null {
    const s = this.sesion();
    if (!s || s.expira <= Date.now()) {
      return null;
    }
    return s.token;
  }

  activa(): boolean {
    return this.token !== null;
  }

  /** Lo que su rol le deja hacer. La API también lo revisa en cada petición. */
  puede(p: PermisoConsola): boolean {
    return this.admin()?.permisos?.includes(p) ?? false;
  }

  debeCambiarPassword(): boolean {
    return this.admin()?.debeCambiarPassword ?? false;
  }

  /** Vuelve a leer su rol (por si el Dueño se lo cambió) sin cerrar la sesión. */
  async refrescar(): Promise<void> {
    const t = this.token;
    const s = this.sesion();
    if (!t || !s) {
      return;
    }
    try {
      const r = await firstValueFrom(
        this.http.get<ApiResponse<AdminConsola>>(`${this.base}/api/consola/auth/yo`, { headers: { Authorization: `Bearer ${t}` } }),
      );
      const g: Guardada = { ...s, admin: r.data! };
      this.sesion.set(g);
      sessionStorage.setItem(LLAVE, JSON.stringify(g));
    } catch {
      // Si la cuenta se desactivó, la siguiente petición de la página la saca a la entrada.
    }
  }

  async entrar(correo: string, password: string): Promise<void> {
    try {
      const r = await firstValueFrom(
        this.http.post<ApiResponse<SesionConsola>>(`${this.base}/api/consola/auth/login`, { correo, password }),
      );
      this.guardar(r.data!);
    } catch (e) {
      throw aUiError(e);
    }
  }

  async cambiarPassword(actual: string, nueva: string): Promise<string> {
    const t = this.token;
    if (!t) {
      throw new UiApiError(401, 'Tu sesión de la consola terminó. Vuelve a entrar.');
    }
    try {
      const r = await firstValueFrom(
        this.http.post<ApiResponse<SesionConsola>>(
          `${this.base}/api/consola/auth/password`,
          { actual, nueva },
          { headers: { Authorization: `Bearer ${t}` } },
        ),
      );
      this.guardar(r.data!);
      return r.messages?.[0] ?? 'Contraseña actualizada.';
    } catch (e) {
      throw aUiError(e, 'No se pudo cambiar la contraseña.');
    }
  }

  async salir(): Promise<void> {
    this.sesion.set(null);
    sessionStorage.removeItem(LLAVE);
    await this.router.navigate(['/consola/entrar']);
  }

  private guardar(s: SesionConsola): void {
    const g: Guardada = { token: s.accessToken, expira: Date.now() + s.expiraEnSegundos * 1000 - 30_000, admin: s.admin };
    this.sesion.set(g);
    sessionStorage.setItem(LLAVE, JSON.stringify(g));
  }
}

function leer(): Guardada | null {
  try {
    const s = sessionStorage.getItem(LLAVE);
    const g = s ? (JSON.parse(s) as Guardada) : null;
    return g && g.expira > Date.now() ? g : null;
  } catch {
    return null;
  }
}

function aUiError(e: unknown, porOmision = 'No se pudo entrar a la consola.'): UiApiError {
  const err = e as { status?: number; error?: { messages?: string[]; errors?: Record<string, string> } };
  if (!err.status) {
    return new UiApiError(0, 'No hay conexión con el servidor. Revisa que la API esté encendida.');
  }
  return new UiApiError(err.status, err.error?.messages?.[0] ?? porOmision, err.error?.errors ?? {});
}
