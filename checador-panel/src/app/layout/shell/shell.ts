import { Permiso, textoPlantilla } from '../../core/auth/permisos';
import { Component, computed, DestroyRef, ElementRef, HostListener, inject, OnInit, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter, map } from 'rxjs';
import { Rol } from '../../core/auth/auth.models';
import { AuthService } from '../../core/auth/auth.service';
import { EmpleadoApi } from '../../core/data/empleado.api';
import { Pendientes, PendientesService } from '../../core/data/pendientes.service';
import { EmpresaActualService } from '../../core/empresa/empresa-actual.service';
import { Empleado } from '../../core/models/empleado.models';
import { AvisoService } from '../../core/ui/aviso.service';
import { ConsolaIcono } from '../../features/consola/nucleo/consola-icono';
import { ContadorAuthService } from '../../features/contador/nucleo/contador-auth.service';
import { Marca } from '../../shared/marca/marca';
import { AvisoPrueba } from '../aviso-prueba/aviso-prueba';

type Grupo = 'inicio' | 'dia' | 'personal' | 'empresa';

interface ItemMenu {
  ruta: string;
  etiqueta: string;
  icono: string;
  grupo: Grupo;
  /** Si viene, solo estos roles; si no, cualquiera con el permiso. */
  roles?: Rol[];
  permiso?: Permiso;
  insignia?: (p: Pendientes) => number;
  alerta?: boolean;
}

interface Resultado {
  tipo: 'empleado' | 'pantalla';
  titulo: string;
  sub: string;
  icono: string;
  ir: () => void;
}

const RH: Rol[] = ['ADMIN_RH'];
const SIN_CONTADOR: Rol[] = ['ADMIN_RH', 'JEFE_AREA'];

/** Contadores de cada insignia (funciones con nombre: el template no lleva arrow functions). */
function insigniaChecadas(p: Pendientes): number {
  return p.checadasPorRevisar + p.checadasRechazadas + p.correccionesPorAprobar + p.desacuerdos + p.aclaraciones;
}
function insigniaAlertas(p: Pendientes): number {
  return p.alertasAbiertas;
}
function insigniaIncidencias(p: Pendientes): number {
  return p.incidenciasPorAprobar;
}

const MENU: ItemMenu[] = [
  { ruta: '/en-vivo', etiqueta: 'Panel en vivo', icono: 'vivo', grupo: 'inicio', roles: SIN_CONTADOR, permiso: 'CHECADAS_VER' },
  { ruta: '/checadas', etiqueta: 'Checadas', icono: 'huella', grupo: 'dia', permiso: 'CHECADAS_VER', insignia: insigniaChecadas },
  { ruta: '/jornadas', etiqueta: 'Jornadas y alertas', icono: 'alarma', grupo: 'dia', permiso: 'CHECADAS_VER', insignia: insigniaAlertas, alerta: true },
  { ruta: '/incidencias', etiqueta: 'Incidencias', icono: 'calendario', grupo: 'dia', permiso: 'INCIDENCIAS_VER', insignia: insigniaIncidencias },
  { ruta: '/empleados', etiqueta: 'Empleados', icono: 'equipo', grupo: 'personal', roles: SIN_CONTADOR, permiso: 'EMPLEADOS_VER' },
  { ruta: '/turnos', etiqueta: 'Turnos y festivos', icono: 'reloj', grupo: 'personal', roles: RH },
  { ruta: '/tablets', etiqueta: 'Tablets y celulares', icono: 'tableta', grupo: 'empresa', roles: SIN_CONTADOR, permiso: 'TABLETS_ADMIN' },
  { ruta: '/reportes', etiqueta: 'Reportes', icono: 'reporte', grupo: 'empresa', permiso: 'REPORTES_VER' },
  { ruta: '/analitica', etiqueta: 'Analítica', icono: 'grafica', grupo: 'empresa', roles: SIN_CONTADOR, permiso: 'ANALITICA' },
  { ruta: '/configuracion', etiqueta: 'Configuración', icono: 'ajustes', grupo: 'empresa', roles: RH },
  { ruta: '/usuarios', etiqueta: 'Usuarios del panel', icono: 'escudo', grupo: 'empresa', roles: RH },
];

const GRUPOS: { id: Grupo; titulo: string | null }[] = [
  { id: 'inicio', titulo: null },
  { id: 'dia', titulo: 'Día a día' },
  { id: 'personal', titulo: 'Personal' },
  { id: 'empresa', titulo: 'Empresa' },
];

const ACTUALIZAR_CADA_MS = 60_000;
const LLAVE_CONTRAIDO = 'presente.panel.menu-contraido';

function normalizar(s: string): string {
  return s.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().trim();
}

function leerContraido(): boolean {
  try {
    return localStorage.getItem(LLAVE_CONTRAIDO) === '1';
  } catch {
    return false;
  }
}

/**
 * Marco del panel de la empresa: menú por grupos con íconos (contraíble), buscador rápido (Ctrl/⌘ + K) de
 * pantallas y empleados, ruta de la pantalla, hora de la última actualización de pendientes y menú del usuario.
 */
@Component({
  selector: 'app-shell',
  imports: [Marca, RouterOutlet, RouterLink, RouterLinkActive, ConsolaIcono, AvisoPrueba],
  templateUrl: './shell.html',
  styleUrl: './shell.scss',
})
export class Shell implements OnInit {
  protected readonly auth = inject(AuthService);
  protected readonly avisos = inject(AvisoService);
  protected readonly contador = inject(ContadorAuthService);
  private readonly empresaActualSrv = inject(EmpresaActualService);
  private readonly empleadosApi = inject(EmpleadoApi);
  private readonly pendientes = inject(PendientesService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly menuAbierto = signal(false);
  protected readonly usuarioAbierto = signal(false);
  protected readonly contraido = signal(leerContraido());

  // ---- Menú ----

  private readonly visibles = computed(() => {
    const rol = this.auth.rol();
    const p = this.pendientes.valores();
    return MENU.filter(
      (m) => rol !== null && (!m.roles || m.roles.includes(rol)) && (!m.permiso || this.auth.puede(m.permiso)),
    ).map((m) => ({
      ...m,
      cuenta: m.insignia ? m.insignia(p) : 0,
    }));
  });

  protected readonly grupos = computed(() =>
    GRUPOS.map((g) => ({ ...g, items: this.visibles().filter((m) => m.grupo === g.id) })).filter((g) => g.items.length > 0),
  );

  protected readonly rolTexto = computed(() => {
    switch (this.auth.rol()) {
      case 'ADMIN_RH':
        return 'Administrador';
      case 'CONTADOR':
        return 'Contador';
      default:
        return textoPlantilla(this.auth.usuario()?.plantilla);
    }
  });

  /** Contador: la empresa en la que está trabajando y las demás a las que puede cambiarse. */
  protected readonly empresaContador = computed(() => {
    const id = this.auth.usuario()?.empresaId;
    return this.contador.empresas().find((e) => e.empresaId === id) ?? null;
  });
  protected readonly empresasActivas = computed(() => this.contador.empresas().filter((e) => e.activo));
  protected readonly cambiandoEmpresa = signal(false);

  protected readonly nombreEmpresa = computed(() =>
    this.auth.esContador() ? (this.empresaContador()?.nombre ?? '') : (this.empresaActualSrv.empresa()?.nombre ?? ''),
  );

  protected readonly nombreUsuario = computed(() =>
    this.auth.esContador() ? (this.contador.contador()?.nombre ?? '') : (this.auth.usuario()?.correo ?? ''),
  );

  protected readonly iniciales = computed(() => {
    if (this.auth.rol() === 'ADMIN_RH') {
      return 'RH';
    }
    const base = this.nombreUsuario().split('@')[0];
    const p = base.split(/[\s._-]+/).filter(Boolean);
    return ((p[0]?.[0] ?? '') + (p.length > 1 ? p[p.length - 1][0] : (p[0]?.[1] ?? ''))).toUpperCase() || '·';
  });

  protected readonly inicialesEmpresa = computed(() => {
    const p = this.nombreEmpresa().split(/\s+/).filter((x) => x.length > 2);
    return (p.slice(0, 2).map((x) => x[0]).join('') || this.nombreEmpresa().slice(0, 2)).toUpperCase();
  });

  // ---- Encabezado ----

  private readonly url = toSignal(
    this.router.events.pipe(
      filter((e): e is NavigationEnd => e instanceof NavigationEnd),
      map((e) => e.urlAfterRedirects),
    ),
    { initialValue: this.router.url },
  );

  protected readonly pantalla = computed(() => {
    const u = this.url().split('?')[0];
    if (u.startsWith('/empleados/')) {
      return 'Ficha del empleado';
    }
    if (u.startsWith('/cambiar-contrasena')) {
      return 'Cambiar mi contraseña';
    }
    return MENU.filter((m) => u.startsWith(m.ruta)).sort((a, b) => b.ruta.length - a.ruta.length)[0]?.etiqueta ?? '';
  });

  /** Ficha de empleado: la miga anterior lleva a la lista. */
  protected readonly enFicha = computed(() => this.url().split('?')[0].startsWith('/empleados/'));

  private readonly ultimaActualizacion = signal<number | null>(null);
  private readonly ahora = signal(Date.now());
  protected readonly actualizadoTexto = computed(() => {
    const t = this.ultimaActualizacion();
    if (!t) {
      return 'Actualizando…';
    }
    const s = Math.max(0, Math.round((this.ahora() - t) / 1000));
    if (s < 15) {
      return 'Actualizado ahora';
    }
    if (s < 60) {
      return `Actualizado hace ${s} s`;
    }
    return `Actualizado hace ${Math.round(s / 60)} min`;
  });

  // ---- Buscador rápido ----

  protected readonly buscadorAbierto = signal(false);
  protected readonly consulta = signal('');
  protected readonly elegido = signal(0);
  private readonly campoBuscar = viewChild<ElementRef<HTMLInputElement>>('campoBuscar');
  private readonly empleados = signal<Empleado[]>([]);
  private empleadosCargados = false;

  protected readonly resultados = computed<Resultado[]>(() => {
    const q = normalizar(this.consulta());
    const pantallas: Resultado[] = this.visibles()
      .filter((o) => !q || normalizar(o.etiqueta).includes(q))
      .map((o) => ({ tipo: 'pantalla', titulo: o.etiqueta, sub: 'Ir a la pantalla', icono: o.icono, ir: () => this.irA(o.ruta) }));
    const gente: Resultado[] = !q
      ? []
      : this.empleados()
          .filter((e) => normalizar(`${e.nombreCompleto} ${e.numeroEmpleado}`).includes(q))
          .slice(0, 8)
          .map((e) => ({
            tipo: 'empleado',
            titulo: e.nombreCompleto,
            sub: `No. ${e.numeroEmpleado} · ${e.sucursal}${e.fechaBaja ? ' · de baja' : ''}`,
            icono: 'persona',
            ir: () => this.irA(`/empleados/${e.empleadoId}`),
          }));
    return [...gente, ...pantallas];
  });

  protected readonly textoBuscador = computed(() =>
    this.auth.puede('EMPLEADOS_VER') && !this.auth.esContador() ? 'Buscar empleado o pantalla' : 'Buscar pantalla',
  );

  ngOnInit(): void {
    void this.refrescarPendientes();
    const intervalo = setInterval(() => void this.refrescarPendientes(), ACTUALIZAR_CADA_MS);
    const reloj = setInterval(() => this.ahora.set(Date.now()), 10_000);
    this.destroyRef.onDestroy(() => {
      clearInterval(intervalo);
      clearInterval(reloj);
    });

    this.router.events
      .pipe(
        filter((e) => e instanceof NavigationEnd),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe(() => {
        this.cerrarMenus();
        void this.refrescarPendientes();
      });
  }

  private async refrescarPendientes(): Promise<void> {
    await this.pendientes.refrescar();
    this.ultimaActualizacion.set(Date.now());
    this.ahora.set(Date.now());
  }

  private async cargarEmpleados(): Promise<void> {
    if (this.empleadosCargados || !this.auth.puede('EMPLEADOS_VER') || this.auth.esContador()) {
      return;
    }
    this.empleadosCargados = true;
    try {
      this.empleados.set(await this.empleadosApi.buscar(undefined, null));
    } catch {
      this.empleadosCargados = false; // el buscador sigue sirviendo para ir a pantallas
    }
  }

  @HostListener('document:keydown', ['$event'])
  protected alTeclear(e: KeyboardEvent): void {
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
      e.preventDefault();
      this.abrirBuscador();
      return;
    }
    if (e.key === 'Escape') {
      this.buscadorAbierto.set(false);
      this.cerrarMenus();
    }
  }

  protected abrirBuscador(): void {
    this.consulta.set('');
    this.elegido.set(0);
    this.buscadorAbierto.set(true);
    this.cerrarMenus();
    void this.cargarEmpleados();
    setTimeout(() => this.campoBuscar()?.nativeElement.focus());
  }

  protected cerrarBuscador(): void {
    this.buscadorAbierto.set(false);
  }

  protected escribir(e: Event): void {
    this.consulta.set((e.target as HTMLInputElement).value);
    this.elegido.set(0);
  }

  protected teclaBuscador(e: KeyboardEvent): void {
    const n = this.resultados().length;
    if (e.key === 'ArrowDown') {
      e.preventDefault();
      this.elegido.set(n ? (this.elegido() + 1) % n : 0);
    } else if (e.key === 'ArrowUp') {
      e.preventDefault();
      this.elegido.set(n ? (this.elegido() - 1 + n) % n : 0);
    } else if (e.key === 'Enter') {
      e.preventDefault();
      this.resultados()[this.elegido()]?.ir();
    }
  }

  private irA(ruta: string): void {
    this.buscadorAbierto.set(false);
    void this.router.navigateByUrl(ruta);
  }

  // ---- Menú y usuario ----

  protected alternarMenu(): void {
    this.menuAbierto.set(!this.menuAbierto());
  }

  protected alternarUsuario(): void {
    this.usuarioAbierto.set(!this.usuarioAbierto());
  }

  protected cerrarMenus(): void {
    this.menuAbierto.set(false);
    this.usuarioAbierto.set(false);
  }

  protected alternarContraido(): void {
    const v = !this.contraido();
    this.contraido.set(v);
    this.usuarioAbierto.set(false);
    try {
      localStorage.setItem(LLAVE_CONTRAIDO, v ? '1' : '0');
    } catch {
      // sin almacenamiento: dura lo que dure la pestaña
    }
  }

  protected salir(): void {
    this.usuarioAbierto.set(false);
    if (this.auth.esContador()) {
      void this.contador.salir();
      return;
    }
    void this.auth.salir();
  }

  protected misClientes(): void {
    void this.contador.volverAClientes();
  }

  protected async cambiarEmpresa(e: Event): Promise<void> {
    const id = Number((e.target as HTMLSelectElement).value);
    if (!id || id === this.auth.usuario()?.empresaId) {
      return;
    }
    this.cambiandoEmpresa.set(true);
    try {
      await this.contador.entrarEmpresa(id);
      void this.refrescarPendientes();
    } catch (err) {
      this.avisos.error(err);
      await this.contador.volverAClientes();
    } finally {
      this.cambiandoEmpresa.set(false);
    }
  }
}
