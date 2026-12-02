import { HttpBackend, HttpClient } from '@angular/common/http';
import { computed, inject, Injectable, signal } from '@angular/core';
import { Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { environment } from '../../../../environments/environment';
import { ApiResponse, UiApiError } from '../../../core/api/api.models';
import { Sesion } from '../../../core/auth/auth.models';
import { AuthService } from '../../../core/auth/auth.service';
import { Contador, EmpresaCliente, SesionContador } from './contador.models';

const LLAVE = 'checador.contador.sesion';
const LLAVE_EMPRESAS = 'checador.contador.empresas';

interface Guardada {
  token: string;
  expira: number;
  contador: Contador;
}

/**
 * Sesión del contador para elegir empresa (aparte de la del panel). Dura una jornada y se guarda en
 * localStorage para poder abrir varias pestañas. Al entrar a una empresa recibe una sesión normal del panel.
 */
@Injectable({ providedIn: 'root' })
export class ContadorAuthService {
  private readonly router = inject(Router);
  private readonly panel = inject(AuthService);
  private readonly http = new HttpClient(inject(HttpBackend));
  private readonly base = environment.apiUrl;

  private readonly sesion = signal<Guardada | null>(leer());
  readonly contador = computed(() => this.sesion()?.contador ?? null);
  readonly debeCambiarPassword = computed(() => this.sesion()?.contador.debeCambiarPassword === true);

  /** Empresas del contador (para el selector "Trabajando en" del panel). */
  readonly empresas = signal<EmpresaCliente[]>(leerEmpresas());

  get token(): string | null {
    const s = this.sesion();
    return s && s.expira > Date.now() ? s.token : null;
  }

  activa(): boolean {
    return this.token !== null;
  }

  async entrar(correo: string, password: string): Promise<void> {
    try {
      const r = await firstValueFrom(
        this.http.post<ApiResponse<SesionContador>>(`${this.base}/api/contador/auth/login`, { correo, password }),
      );
      this.guardar(r.data!);
    } catch (e) {
      throw aUiError(e);
    }
  }

  async cambiarPassword(actual: string, nueva: string): Promise<string> {
    try {
      const r = await firstValueFrom(
        this.http.post<ApiResponse<SesionContador>>(`${this.base}/api/contador/auth/password`, { actual, nueva },
          { headers: this.cabeceras() }),
      );
      this.guardar(r.data!);
      return r.messages?.[0] ?? 'Contraseña actualizada.';
    } catch (e) {
      throw aUiError(e, 'No se pudo cambiar la contraseña.');
    }
  }

  recordarEmpresas(lista: EmpresaCliente[]): void {
    this.empresas.set(lista);
    localStorage.setItem(LLAVE_EMPRESAS, JSON.stringify(lista));
  }

  /** Pide una sesión del panel dentro de la empresa y entra a sus checadas. */
  async entrarEmpresa(empresaId: number): Promise<void> {
    if (this.panel.usuario()) {
      await this.panel.soltar();
    }
    try {
      const r = await firstValueFrom(
        this.http.post<ApiResponse<Sesion>>(`${this.base}/api/contador/empresas/${empresaId}/entrar`, {},
          { headers: this.cabeceras() }),
      );
      this.panel.usarSesion(r.data!);
    } catch (e) {
      const err = aUiError(e, 'No se pudo entrar a la empresa.');
      if (err.status === 401) {
        await this.salir();
      }
      throw err;
    }
    await this.router.navigateByUrl('/checadas');
  }

  /** Cierra la sesión del panel (si hay) y vuelve a "Mis clientes". */
  async volverAClientes(): Promise<void> {
    if (this.panel.usuario()) {
      await this.panel.salir(true, '/contador');
    } else {
      await this.router.navigate(['/contador']);
    }
  }

  async salir(): Promise<void> {
    if (this.panel.esContador()) {
      await this.panel.salir(true, '/contador/entrar');
    }
    this.sesion.set(null);
    localStorage.removeItem(LLAVE);
    localStorage.removeItem(LLAVE_EMPRESAS);
    this.empresas.set([]);
    await this.router.navigate(['/contador/entrar']);
  }

  private cabeceras(): Record<string, string> {
    const t = this.token;
    if (!t) {
      throw new UiApiError(401, 'Tu sesión terminó. Vuelve a entrar.');
    }
    return { Authorization: `Bearer ${t}` };
  }

  private guardar(s: SesionContador): void {
    const g: Guardada = { token: s.accessToken, expira: Date.now() + s.expiraEnSegundos * 1000 - 30_000, contador: s.contador };
    this.sesion.set(g);
    localStorage.setItem(LLAVE, JSON.stringify(g));
  }
}

function leer(): Guardada | null {
  try {
    const s = localStorage.getItem(LLAVE);
    const g = s ? (JSON.parse(s) as Guardada) : null;
    return g && g.expira > Date.now() ? g : null;
  } catch {
    return null;
  }
}

function leerEmpresas(): EmpresaCliente[] {
  try {
    return JSON.parse(localStorage.getItem(LLAVE_EMPRESAS) ?? '[]') as EmpresaCliente[];
  } catch {
    return [];
  }
}

function aUiError(e: unknown, porOmision = 'No se pudo entrar.'): UiApiError {
  if (e instanceof UiApiError) {
    return e;
  }
  const err = e as { status?: number; error?: { messages?: string[]; errors?: Record<string, string> } };
  if (!err.status) {
    return new UiApiError(0, 'No hay conexión con el servidor. Revisa que la API esté encendida.');
  }
  return new UiApiError(err.status, err.error?.messages?.[0] ?? porOmision, err.error?.errors ?? {});
}
