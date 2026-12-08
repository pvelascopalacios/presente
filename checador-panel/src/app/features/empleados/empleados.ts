import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { GafeteApi } from '../../core/data/gafete.api';
import { EmpleadoApi } from '../../core/data/empleado.api';
import { Empleado, Firma } from '../../core/models/empleado.models';
import { AvisoService } from '../../core/ui/aviso.service';
import { antiguedad, fechaNumerica, iniciales } from '../../core/ui/formato';
import { ConsolaIcono } from '../consola/nucleo/consola-icono';
import { PanelLateral } from '../../shared/panel-lateral/panel-lateral';
import { EmpleadoForm } from './empleado-form/empleado-form';

type Filtro = 'ACTIVOS' | 'BAJAS' | 'TODOS';
/** Atajos de los avisos de arriba. */
type Aviso = 'SIN_ACUERDO' | 'SOLO_PIN' | null;

const TONOS = ['t1', 't2', 't3', 't4', 't5'];


@Component({
  selector: 'app-empleados',
  imports: [RouterLink, PanelLateral, EmpleadoForm, ConsolaIcono],
  templateUrl: './empleados.html',
  styleUrl: './empleados.scss',
})
export class EmpleadosPagina implements OnInit {
  private readonly api = inject(EmpleadoApi);
  private readonly avisos = inject(AvisoService);
  private readonly gafetes = inject(GafeteApi);
  private readonly router = inject(Router);
  protected readonly auth = inject(AuthService);

  protected readonly empleados = signal<Empleado[]>([]);
  protected readonly firmas = signal<Firma[]>([]);
  protected readonly busqueda = signal('');
  protected readonly filtro = signal<Filtro>('ACTIVOS');
  protected readonly aviso = signal<Aviso>(null);
  protected readonly sucursal = signal('');
  protected readonly area = signal('');
  protected readonly cargando = signal(true);
  protected readonly formAbierto = signal(false);

  private readonly firmados = computed(() => new Set(this.firmas().filter((x) => x.firmado).map((x) => x.empleadoId)));

  protected readonly sucursales = computed(() => [...new Set(this.empleados().map((e) => e.sucursal))].sort((a, b) => a.localeCompare(b, 'es')));
  protected readonly areas = computed(() =>
    [...new Set(this.empleados().map((e) => e.area).filter((x): x is string => !!x))].sort((a, b) => a.localeCompare(b, 'es')),
  );

  /** Credenciales: de los activos que se ven con los filtros actuales. */
  protected readonly paraCredencial = computed(() => this.filas().filter((f) => f.e.activo).map((f) => f.e.empleadoId));
  protected readonly imprimiendo = signal(false);

  protected async credenciales(): Promise<void> {
    this.imprimiendo.set(true);
    try {
      await this.gafetes.credenciales(this.paraCredencial(), null);
      this.avisos.ok('Credenciales descargadas. Imprime al 100 % (tamaño real) y recorta por las guías.');
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.imprimiendo.set(false);
    }
  }

  protected readonly filas = computed(() => {
    const q = this.busqueda().trim().toLowerCase();
    const f = this.filtro();
    const av = this.aviso();
    const suc = this.sucursal();
    const ar = this.area();
    const firmados = this.firmados();
    const hayFirmas = this.firmas().length > 0;
    return this.empleados()
      .filter((e) => (f === 'TODOS' ? true : f === 'ACTIVOS' ? e.activo : !e.activo))
      .filter((e) => !suc || e.sucursal === suc)
      .filter((e) => !ar || e.area === ar)
      .filter((e) => av !== 'SIN_ACUERDO' || (hayFirmas && !firmados.has(e.empleadoId)))
      .filter((e) => av !== 'SOLO_PIN' || e.metodoChecada === 'PIN')
      .filter(
        (e) =>
          !q ||
          e.nombreCompleto.toLowerCase().includes(q) ||
          e.numeroEmpleado.toLowerCase().includes(q) ||
          (e.correo ?? '').toLowerCase().includes(q),
      )
      .sort((a, b) => Number(b.activo) - Number(a.activo) || a.nombreCompleto.localeCompare(b.nombreCompleto, 'es'))
      .map((e) => ({
        e,
        iniciales: iniciales(e.nombreCompleto),
        tono: e.activo ? TONOS[e.empleadoId % TONOS.length] : 'off',
        areaPuesto: [e.area, e.puesto].filter(Boolean).join(' · ') || '—',
        sub: [`No. ${e.numeroEmpleado}`, e.activo && e.jefe ? `jefe: ${e.jefe}` : null, !e.activo && e.fechaBaja ? `baja ${fechaNumerica(e.fechaBaja)}` : null]
          .filter(Boolean)
          .join(' · '),
        metodo: e.metodoChecada === 'FACIAL' ? 'Rostro + PIN' : 'Solo PIN',
        acuerdo: firmados.has(e.empleadoId),
        antiguedad: e.activo ? antiguedad(e.fechaIngreso) : '',
        conserva: !e.activo && e.conservarHasta ? `se guarda hasta ${fechaNumerica(e.conservarHasta)}` : '',
      }));
  });

  protected readonly conteos = computed(() => {
    const l = this.empleados();
    const activos = l.filter((e) => e.activo);
    const firmados = this.firmados();
    return {
      activos: activos.length,
      bajas: l.length - activos.length,
      todos: l.length,
      sucursales: this.sucursales().length,
      sinAcuerdo: this.firmas().length > 0 ? activos.filter((e) => !firmados.has(e.empleadoId)).length : 0,
      soloPin: activos.filter((e) => e.metodoChecada === 'PIN').length,
    };
  });

  protected readonly hayFiltro = computed(
    () => !!this.busqueda().trim() || !!this.sucursal() || !!this.area() || this.aviso() !== null || this.filtro() !== 'ACTIVOS',
  );

  protected elegirAviso(a: Aviso): void {
    const nuevo = this.aviso() === a ? null : a;
    this.aviso.set(nuevo);
    if (nuevo) {
      this.filtro.set('ACTIVOS');
    }
  }

  protected limpiar(): void {
    this.busqueda.set('');
    this.sucursal.set('');
    this.area.set('');
    this.aviso.set(null);
    this.filtro.set('ACTIVOS');
  }

  protected abrir(id: number): void {
    void this.router.navigate(['/empleados', id]);
  }

  ngOnInit(): void {
    void this.cargar();
  }

  protected abrirAlta(): void {
    this.formAbierto.set(true);
  }

  protected cerrarAlta(): void {
    this.formAbierto.set(false);
  }

  protected async alGuardar(e: Empleado): Promise<void> {
    this.formAbierto.set(false);
    await this.router.navigate(['/empleados', e.empleadoId]);
  }

  protected leerValor(e: Event): string {
    return (e.target as HTMLInputElement).value;
  }

  private async cargar(): Promise<void> {
    this.cargando.set(true);
    try {
      const [empleados, firmas] = await Promise.all([this.api.buscar(undefined, null), this.api.firmas().catch(() => [])]);
      this.empleados.set(empleados);
      this.firmas.set(firmas);
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.cargando.set(false);
    }
  }
}
