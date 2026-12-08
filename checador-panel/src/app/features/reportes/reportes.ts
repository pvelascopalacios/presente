import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ApiHttpService } from '../../core/api/api-http.service';
import { AuthService } from '../../core/auth/auth.service';
import { EmpleadoApi } from '../../core/data/empleado.api';
import { FiscalApi } from '../../core/data/fiscal.api';
import { RazonSocial } from '../../core/models/fiscal.models';
import { Empleado } from '../../core/models/empleado.models';
import { AvisoService } from '../../core/ui/aviso.service';
import { fechaIso, hoyIso, lunesDe, sumarDias } from '../../core/ui/formato';

export interface Periodo {
  etiqueta: string;
  desde: string;
  hasta: string;
}

@Component({
  selector: 'app-reportes',
  imports: [RouterLink],
  templateUrl: './reportes.html',
  styleUrl: './reportes.scss',
})
export class ReportesPagina implements OnInit {
  private readonly http = inject(ApiHttpService);
  private readonly empleadoApi = inject(EmpleadoApi);
  private readonly avisos = inject(AvisoService);
  private readonly fiscalApi = inject(FiscalApi);
  protected readonly auth = inject(AuthService);

  protected readonly periodos = periodosRapidos();
  protected readonly desde = signal(this.periodos[2].desde);
  protected readonly hasta = signal(this.periodos[2].hasta);
  protected readonly empleados = signal<Empleado[]>([]);
  protected readonly empleadoId = signal(0);
  protected readonly descargando = signal<string | null>(null);

  protected readonly periodoActivo = computed(() =>
    this.periodos.find((p) => p.desde === this.desde() && p.hasta === this.hasta())?.etiqueta ?? null,
  );

  /** Reportes de nómina: todos los que entran a Reportes (cada quien con la gente que ve). */
  protected readonly nomina = computed(() => this.auth.puede('REPORTES_VER'));
  protected readonly aMedida = computed(() => this.auth.puede('REPORTES_MEDIDA'));

  protected readonly rangoInvalido = computed(() => this.hasta() < this.desde());

  // ---------- Razón social y registro patronal (filtro de los reportes de nómina) ----------
  protected readonly razones = signal<RazonSocial[]>([]);
  protected readonly razonSocialId = signal(0);
  protected readonly registroPatronalId = signal(0);
  protected readonly porRegistro = signal(false);
  /** Solo se muestra si la empresa capturó registros patronales. */
  protected readonly hayFiscal = computed(() => this.razones().some((r) => r.registros.length > 0) || this.razones().length > 1);
  protected readonly registrosVisibles = computed(() =>
    this.razones()
      .filter((r) => r.activo && (!this.razonSocialId() || r.razonSocialId === this.razonSocialId()))
      .flatMap((r) => r.registros.filter((x) => x.activo).map((x) => ({ id: x.registroPatronalId, texto: `${x.clave} · ${r.nombre}` }))),
  );

  ngOnInit(): void {
    if (this.nomina()) {
      void this.cargarEmpleados();
      void this.fiscalApi.listar().then((l) => this.razones.set(l.filter((r) => r.activo))).catch(() => undefined);
    }
  }

  protected elegirRazon(e: Event): void {
    this.razonSocialId.set(Number((e.target as HTMLSelectElement).value));
    if (!this.registrosVisibles().some((r) => r.id === this.registroPatronalId())) {
      this.registroPatronalId.set(0);
    }
  }

  protected elegirRegistro(e: Event): void {
    this.registroPatronalId.set(Number((e.target as HTMLSelectElement).value));
  }

  /** Parámetros del filtro para asistencia, concentrado y horas extra. */
  private filtroFiscal(): Record<string, string | number> {
    const p: Record<string, string | number> = {};
    if (this.razonSocialId()) {
      p['razonSocialId'] = this.razonSocialId();
    }
    if (this.registroPatronalId()) {
      p['registroPatronalId'] = this.registroPatronalId();
    }
    if (this.porRegistro() && !this.registroPatronalId()) {
      p['porRegistro'] = 'true';
    }
    return p;
  }

  protected elegirPeriodo(p: Periodo): void {
    this.desde.set(p.desde);
    this.hasta.set(p.hasta);
  }

  protected elegirEmpleado(e: Event): void {
    this.empleadoId.set(Number((e.target as HTMLSelectElement).value));
  }

  protected leerValor(e: Event): string {
    return (e.target as HTMLInputElement).value;
  }

  protected async asistencia(): Promise<void> {
    await this.descargar('asistencia', '/api/reportes/asistencia', this.filtroFiscal(), 'asistencia.xlsx');
  }

  protected async concentrado(): Promise<void> {
    await this.descargar('concentrado', '/api/reportes/concentrado-nomina', this.filtroFiscal(), 'concentrado-nomina.xlsx');
  }

  protected async checadas(): Promise<void> {
    await this.descargar('checadas', '/api/reportes/checadas', {}, 'checadas.xlsx');
  }

  protected async horasExtra(): Promise<void> {
    await this.descargar('extra', '/api/reportes/horas-extra', this.filtroFiscal(), 'horas-extra.xlsx');
  }

  protected async registro(formato: 'pdf' | 'xlsx'): Promise<void> {
    if (!this.empleadoId()) {
      this.avisos.info('Elige al empleado.');
      return;
    }
    await this.descargar('registro-' + formato, '/api/reportes/registro-jornada', { empleadoId: this.empleadoId(), formato },
      `registro-jornada.${formato}`);
  }

  private async descargar(clave: string, url: string, extra: Record<string, string | number>, nombre: string): Promise<void> {
    if (this.rangoInvalido()) {
      this.avisos.info('La fecha final no puede ser anterior a la inicial.');
      return;
    }
    this.descargando.set(clave);
    try {
      await this.http.descargar(url, { desde: this.desde(), hasta: this.hasta(), ...extra }, nombre);
      this.avisos.ok('Reporte descargado.');
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.descargando.set(null);
    }
  }

  private async cargarEmpleados(): Promise<void> {
    try {
      // También los dados de baja: su registro de jornada se puede pedir después.
      this.empleados.set(await this.empleadoApi.buscar(undefined, null));
    } catch (e) {
      this.avisos.error(e);
    }
  }
}

export function periodosRapidos(): Periodo[] {
  const hoy = hoyIso();
  const lunes = lunesDe(hoy);
  const d = new Date();
  const a = d.getFullYear();
  const m = d.getMonth();
  const inicioMes = fechaIso(new Date(a, m, 1));
  const finMesPasado = fechaIso(new Date(a, m, 0));
  const inicioMesPasado = fechaIso(new Date(a, m - 1, 1));
  const lista: Periodo[] = [
    { etiqueta: 'Esta semana', desde: lunes, hasta: hoy },
    { etiqueta: 'Semana pasada', desde: sumarDias(lunes, -7), hasta: sumarDias(lunes, -1) },
    d.getDate() > 15
      ? { etiqueta: '1ª quincena de este mes', desde: inicioMes, hasta: fechaIso(new Date(a, m, 15)) }
      : { etiqueta: '2ª quincena del mes pasado', desde: fechaIso(new Date(a, m - 1, 16)), hasta: finMesPasado },
    { etiqueta: 'Este mes', desde: inicioMes, hasta: hoy },
    { etiqueta: 'Mes pasado', desde: inicioMesPasado, hasta: finMesPasado },
  ];
  return lista;
}
