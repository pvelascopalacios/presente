import { Marca } from '../../../shared/marca/marca';
import { Component, computed, DestroyRef, ElementRef, HostListener, inject, OnInit, signal, viewChild } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter, map } from 'rxjs';
import { AvisoService } from '../../../core/ui/aviso.service';
import { SolicitudesNuevas } from '../nucleo/solicitudes-nuevas.service';
import { ConsolaApi } from '../nucleo/consola.api';
import { ConsolaAuthService } from '../nucleo/consola-auth.service';
import { ConsolaIcono } from '../nucleo/consola-icono';
import { ConsolaTemaService } from '../nucleo/consola-tema.service';
import { EmpresaConsola, PermisoConsola, ROL_TEXTO } from '../nucleo/consola.models';

interface Opcion {
  ruta: string;
  etiqueta: string;
  icono: string;
  permiso: PermisoConsola | null;
  grupo: 'principal' | 'admin';
}

interface Resultado {
  tipo: 'empresa' | 'pantalla';
  titulo: string;
  sub: string;
  icono: string;
  ir: () => void;
}

const OPCIONES: Opcion[] = [
  { ruta: '/consola/empresas', etiqueta: 'Empresas', icono: 'empresas', permiso: 'VER', grupo: 'principal' },
  { ruta: '/consola/empresas/nueva', etiqueta: 'Nueva empresa', icono: 'nueva', permiso: 'ALTA', grupo: 'principal' },
  { ruta: '/consola/solicitudes', etiqueta: 'Solicitudes', icono: 'mensaje', permiso: 'VER', grupo: 'principal' },
  { ruta: '/consola/contadores', etiqueta: 'Contadores', icono: 'contadores', permiso: 'SOPORTE', grupo: 'principal' },
  { ruta: '/consola/equipo', etiqueta: 'Equipo', icono: 'equipo', permiso: 'EQUIPO', grupo: 'admin' },
  { ruta: '/consola/actividad', etiqueta: 'Actividad', icono: 'actividad', permiso: 'EQUIPO', grupo: 'admin' },
  { ruta: '/consola/cuenta', etiqueta: 'Mi cuenta', icono: 'cuenta', permiso: null, grupo: 'admin' },
];

/**
 * Marco de la consola: menú lateral índigo (para no confundirla con el panel de una empresa), encabezado con
 * la ruta, buscador rápido (Ctrl/⌘ + K), modo oscuro y avisos.
 */
@Component({
  selector: 'app-consola-layout',
  imports: [Marca, RouterOutlet, RouterLink, RouterLinkActive, ConsolaIcono],
  templateUrl: './consola-layout.html',
  styleUrl: './consola-layout.scss',
  host: { '[attr.data-tema]': 'tema.tema()' },
})
export class ConsolaLayout implements OnInit {
  protected readonly auth = inject(ConsolaAuthService);
  protected readonly avisos = inject(AvisoService);
  protected readonly tema = inject(ConsolaTemaService);
  private readonly api = inject(ConsolaApi);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly menuAbierto = signal(false);
  protected readonly usuarioAbierto = signal(false);

  // ---- Menú ----

  /** Según el rol; con contraseña temporal, solo Mi cuenta. */
  private readonly visibles = computed(() => {
    this.auth.admin();
    if (this.auth.debeCambiarPassword()) {
      return OPCIONES.filter((o) => o.permiso === null);
    }
    return OPCIONES.filter((o) => o.permiso === null || this.auth.puede(o.permiso));
  });

  protected readonly principal = computed(() => this.visibles().filter((o) => o.grupo === 'principal'));
  /** Equipo y Actividad; Mi cuenta va en el menú del usuario. */
  protected readonly admin = computed(() => this.visibles().filter((o) => o.grupo === 'admin' && o.permiso !== null));

  protected readonly rolTexto = computed(() => {
    const r = this.auth.admin()?.rol;
    return r ? ROL_TEXTO[r] : '';
  });

  protected readonly iniciales = computed(() => {
    const p = (this.auth.admin()?.nombre ?? '').trim().split(/\s+/).filter(Boolean);
    return ((p[0]?.[0] ?? '') + (p.length > 1 ? p[p.length - 1][0] : '')).toUpperCase() || '·';
  });

  /** Empresas para el buscador y el contador de vencidas del menú. */
  private readonly empresas = signal<EmpresaConsola[]>([]);
  /** Solicitudes del formulario de la página que nadie ha atendido. */
  private readonly solicitudesNuevas = inject(SolicitudesNuevas);
  protected readonly nuevas = this.solicitudesNuevas.total;
  protected readonly vencidas = computed(() => this.empresas().filter((e) => e.estadoPago === 'VENCIDO').length);

  // ---- Encabezado ----

  private readonly url = toSignal(
    this.router.events.pipe(
      filter((e): e is NavigationEnd => e instanceof NavigationEnd),
      map((e) => e.urlAfterRedirects),
    ),
    { initialValue: this.router.url },
  );

  /** "Empresas", "Nueva empresa"… para la ruta del encabezado y el título de la barra en celular. */
  protected readonly pantalla = computed(() => {
    const u = this.url().split('?')[0];
    const exacta = OPCIONES.find((o) => o.ruta === u);
    return exacta?.etiqueta ?? OPCIONES.filter((o) => u.startsWith(o.ruta)).sort((a, b) => b.ruta.length - a.ruta.length)[0]?.etiqueta ?? 'Consola';
  });

  // ---- Buscador rápido ----

  protected readonly buscadorAbierto = signal(false);
  protected readonly consulta = signal('');
  protected readonly elegido = signal(0);
  private readonly campoBuscar = viewChild<ElementRef<HTMLInputElement>>('campoBuscar');

  protected readonly resultados = computed<Resultado[]>(() => {
    const q = normalizar(this.consulta());
    const pantallas: Resultado[] = this.visibles()
      .filter((o) => !q || normalizar(o.etiqueta).includes(q))
      .map((o) => ({ tipo: 'pantalla', titulo: o.etiqueta, sub: 'Ir a la pantalla', icono: o.icono, ir: () => this.irA(o.ruta) }));
    const empresas: Resultado[] = !this.auth.puede('VER')
      ? []
      : this.empresas()
          .filter((e) => !q || normalizar(`${e.nombre} ${e.razonSocial} ${e.rfc ?? ''} ${e.clave}`).includes(q))
          .slice(0, 8)
          .map((e) => ({
            tipo: 'empresa',
            titulo: e.nombre,
            sub: `${e.clave} · ${e.empleados} empleados`,
            icono: 'empresas',
            ir: () => this.irAEmpresa(e.empresaId),
          }));
    return q ? [...empresas, ...pantallas] : [...pantallas, ...empresas.slice(0, 5)];
  });

  ngOnInit(): void {
    void this.auth.refrescar();
    void this.cargarEmpresas();
    // El contador de vencidas y el de solicitudes nuevas se mantienen al día sin recargar la página.
    const t = setInterval(() => void this.cargarEmpresas(), 120_000);
    this.destroyRef.onDestroy(() => clearInterval(t));
  }

  private async cargarEmpresas(): Promise<void> {
    if (!this.auth.puede('VER') || this.auth.debeCambiarPassword()) {
      return;
    }
    void this.solicitudesNuevas.refrescar();
    try {
      this.empresas.set(await this.api.empresas());
    } catch {
      // El buscador sigue sirviendo para ir a pantallas.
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
      this.usuarioAbierto.set(false);
      this.menuAbierto.set(false);
    }
  }

  protected abrirBuscador(): void {
    this.consulta.set('');
    this.elegido.set(0);
    this.buscadorAbierto.set(true);
    this.menuAbierto.set(false);
    void this.cargarEmpresas();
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

  private irAEmpresa(id: number): void {
    this.buscadorAbierto.set(false);
    void this.router.navigate(['/consola/empresas'], { queryParams: { empresa: id } });
  }

  // ---- Menú y usuario ----

  protected alternarMenu(): void {
    this.menuAbierto.update((v) => !v);
  }

  protected alternarUsuario(): void {
    this.usuarioAbierto.update((v) => !v);
  }

  protected cerrarMenus(): void {
    this.menuAbierto.set(false);
    this.usuarioAbierto.set(false);
  }

  protected salir(): Promise<void> {
    this.usuarioAbierto.set(false);
    return this.auth.salir();
  }
}

function normalizar(s: string): string {
  return s.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().trim();
}
