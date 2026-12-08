import { Component, computed, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { debounceTime } from 'rxjs';
import { mensajeDe } from '../../core/api/api-http.service';
import { UiApiError } from '../../core/api/api.models';
import { AuthService } from '../../core/auth/auth.service';
import { JornadaApi } from '../../core/data/jornada.api';
import { PanelApi } from '../../core/data/panel.api';
import { PendientesService } from '../../core/data/pendientes.service';
import { EstadoIncidencia, Incidencia, TipoIncidencia, Vacaciones } from '../../core/models/jornada.models';
import { EmpleadoResumen } from '../../core/models/panel.models';
import { AvisoService } from '../../core/ui/aviso.service';
import { diaCorto, fechaNumerica, hoyIso, lunesDe, periodo, sumarDias } from '../../core/ui/formato';
import { ConsolaIcono } from '../consola/nucleo/consola-icono';

type Filtro = EstadoIncidencia | 'TODAS';
type Vista = 'APROBAR' | 'CALENDARIO' | 'TODAS';
type Tono = 'vac' | 'inc' | 'per' | 'fj';

const DIAS_CALENDARIO = 14;

/** Color de cada tipo: vacaciones, incapacidad, permiso o el resto (faltas justificadas y otros). */
function tonoDe(tipo: { nombre: string; clave: string; descuentaVacaciones?: boolean }): Tono {
  const n = `${tipo.nombre} ${tipo.clave}`.toLowerCase();
  if (tipo.descuentaVacaciones || n.includes('vacac')) {
    return 'vac';
  }
  if (n.includes('incap')) {
    return 'inc';
  }
  if (n.includes('permiso')) {
    return 'per';
  }
  return 'fj';
}

const ESTADO: Record<EstadoIncidencia, { texto: string; clase: string }> = {
  SOLICITADA: { texto: 'Por aprobar', clase: 'aviso' },
  APROBADA: { texto: 'Aprobada', clase: 'ok' },
  RECHAZADA: { texto: 'Rechazada', clase: 'error' },
  CANCELADA: { texto: 'Cancelada', clase: 'neutro' },
};

@Component({
  selector: 'app-incidencias',
  imports: [ReactiveFormsModule, ConsolaIcono],
  templateUrl: './incidencias.html',
  styleUrl: './incidencias.scss',
})
export class IncidenciasPagina implements OnInit {
  private readonly api = inject(JornadaApi);
  private readonly panelApi = inject(PanelApi);
  private readonly avisos = inject(AvisoService);
  private readonly pendientes = inject(PendientesService);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly auth = inject(AuthService);

  protected readonly vista = signal<Vista>('APROBAR');
  protected readonly panelAbierto = signal(false);
  protected readonly busqueda = signal('');
  protected readonly menuId = signal<number | null>(null);
  /** Saldo de vacaciones de quienes tienen vacaciones por aprobar (para la barra de cada tarjeta). */
  protected readonly saldos = signal<Record<number, Vacaciones>>({});
  protected readonly inicioCal = signal(lunesDe(hoyIso()));
  protected readonly elegidaCalId = signal<number | null>(null);
  protected readonly filtro = signal<Filtro>('TODAS');
  protected readonly lista = signal<Incidencia[]>([]);
  protected readonly porAprobar = signal<Incidencia[]>([]);
  protected readonly tipos = signal<TipoIncidencia[]>([]);
  protected readonly empleados = signal<EmpleadoResumen[]>([]);
  protected readonly cargando = signal(true);
  protected readonly enviando = signal(false);
  protected readonly errorForm = signal<string | null>(null);

  // Vista previa del formulario
  protected readonly dias = signal<number | null>(null);
  protected readonly saldo = signal<Vacaciones | null>(null);

  // Acciones en línea (rechazar, cancelar, ajustar saldo)
  protected readonly rechazandoId = signal<number | null>(null);
  protected readonly cancelandoId = signal<number | null>(null);
  protected readonly textoAccion = signal('');
  protected readonly ajustando = signal(false);
  protected readonly ajusteDias = signal('');
  protected readonly ajusteMotivo = signal('');

  protected readonly form = inject(FormBuilder).nonNullable.group({
    empleadoId: [0, Validators.min(1)],
    tipoIncidenciaId: [0, Validators.min(1)],
    fechaInicio: [hoyIso(), Validators.required],
    fechaFin: [hoyIso(), Validators.required],
    folio: [''],
    motivo: ['', [Validators.required, Validators.minLength(5), Validators.maxLength(500)]],
  });

  private readonly valoresForm = signal(this.form.getRawValue());

  protected readonly tipoElegido = computed(() =>
    this.tipos().find((t) => t.tipoIncidenciaId === this.valoresForm().tipoIncidenciaId) ?? null,
  );

  protected readonly quedarian = computed(() => {
    const s = this.saldo();
    const d = this.dias();
    return s && d != null && this.tipoElegido()?.descuentaVacaciones ? s.disponibles - d : null;
  });

  /** Puede aprobar: lo que registre queda aprobado y ve los botones de aprobar y rechazar. */
  protected readonly aprueba = computed(() => !this.auth.esContador() && this.auth.puede('INCIDENCIAS_APROBAR'));
  protected readonly registra = computed(() => !this.auth.esContador() && this.auth.puede('INCIDENCIAS_REGISTRAR'));
  protected readonly textoBoton = computed(() => (this.aprueba() ? 'Registrar (queda aprobada)' : 'Enviar solicitud'));

  protected readonly filas = computed(() => {
    const q = this.busqueda().trim().toLowerCase();
    return this.lista()
      .filter((i) => !q || i.nombre.toLowerCase().includes(q) || i.numeroEmpleado.includes(q))
      .map((i) => ({
      i,
      estadoTexto: ESTADO[i.estado].texto,
      estadoClase: ESTADO[i.estado].clase,
      fechas: periodo(i.fechaInicio, i.fechaFin),
      detalleTipo: i.folio ? `Folio ${i.folio}` : i.conGoce ? 'Con goce' : 'Sin goce',
        cancelable: i.estado === 'APROBADA' ? this.aprueba() : i.estado === 'SOLICITADA' && (this.aprueba() || this.registra()),
        tono: this.tono(i),
      }));
  });

  protected readonly pendientesVista = computed(() =>
    this.porAprobar().map((i) => {
      const tono = this.tono(i);
      const s = tono === 'vac' ? this.saldos()[i.empleadoId] : undefined;
      let saldo: { antes: number; despues: number; tomadosPct: number; estaPct: number; detalle: string } | null = null;
      if (s) {
        // En trámite ya incluye esta solicitud: lo disponible "antes" la suma de vuelta.
        const antes = s.disponibles + i.diasLaborables;
        const total = Math.max(1, s.ganados + s.ajustes);
        saldo = {
          antes,
          despues: s.disponibles,
          tomadosPct: Math.min(100, Math.round((s.tomados / total) * 100)),
          estaPct: Math.min(100, Math.round((i.diasLaborables / total) * 100)),
          detalle: `${s.ganados + s.ajustes} ganados · ${s.tomados} tomados · ${i.diasLaborables} de esta solicitud`,
        };
      }
      return { i, fechas: periodo(i.fechaInicio, i.fechaFin), tono, saldo };
    }),
  );

  // ---------- Calendario ----------

  protected readonly diasCal = computed(() => {
    const hoy = hoyIso();
    return Array.from({ length: DIAS_CALENDARIO }, (_, k) => {
      const f = sumarDias(this.inicioCal(), k);
      const [, , d] = f.split('-').map(Number);
      return { fecha: f, letra: diaCorto(f).slice(0, 2), dia: d, esHoy: f === hoy, finde: k % 7 >= 5 };
    });
  });

  protected readonly rangoCal = computed(() => periodo(this.inicioCal(), sumarDias(this.inicioCal(), DIAS_CALENDARIO - 1)));

  /** Una fila por empleado con sus barras dentro de las dos semanas (sin rechazadas ni canceladas). */
  protected readonly filasCal = computed(() => {
    const ini = this.inicioCal();
    const fin = sumarDias(ini, DIAS_CALENDARIO - 1);
    const porEmpleado = new Map<number, { nombre: string; barras: { i: Incidencia; col: string; tono: Tono; pendiente: boolean; texto: string }[] }>();
    for (const i of this.todasCal()) {
      if (i.estado === 'RECHAZADA' || i.estado === 'CANCELADA' || i.fechaFin < ini || i.fechaInicio > fin) {
        continue;
      }
      const desde = i.fechaInicio < ini ? ini : i.fechaInicio;
      const hasta = i.fechaFin > fin ? fin : i.fechaFin;
      const a = diasEntre(ini, desde) + 2;
      const b = diasEntre(ini, hasta) + 3;
      const fila = porEmpleado.get(i.empleadoId) ?? { nombre: i.nombre, barras: [] };
      fila.barras.push({
        i,
        col: `${a} / ${b}`,
        tono: this.tono(i),
        pendiente: i.estado === 'SOLICITADA',
        texto: i.folio ? `${i.tipo} · ${i.folio}` : i.tipo,
      });
      porEmpleado.set(i.empleadoId, fila);
    }
    return [...porEmpleado.entries()]
      .map(([id, f]) => ({ id, ...f }))
      .sort((x, y) => x.nombre.localeCompare(y.nombre, 'es'));
  });

  protected readonly elegidaCal = computed(() => {
    const id = this.elegidaCalId();
    const i = id ? this.todasCal().find((x) => x.incidenciaId === id) : undefined;
    if (!i) {
      return null;
    }
    return {
      i,
      fechas: periodo(i.fechaInicio, i.fechaFin),
      estadoTexto: ESTADO[i.estado].texto,
      estadoClase: ESTADO[i.estado].clase,
      tono: this.tono(i),
      cancelable: i.estado === 'APROBADA' ? this.aprueba() : i.estado === 'SOLICITADA' && (this.aprueba() || this.registra()),
    };
  });

  /** Todas las incidencias del rango que regresa la API (para el calendario, sin depender del filtro de la lista). */
  private readonly todasCal = signal<Incidencia[]>([]);

  protected readonly fechaNumerica = fechaNumerica;

  ngOnInit(): void {
    void this.cargarCatalogos();
    void this.cargar();
    this.form.valueChanges.pipe(debounceTime(300), takeUntilDestroyed(this.destroyRef)).subscribe(() => {
      const anterior = this.valoresForm();
      const v = this.form.getRawValue();
      this.valoresForm.set(v);
      if (v.empleadoId !== anterior.empleadoId) {
        void this.cargarSaldo(v.empleadoId);
      }
      if (v.empleadoId !== anterior.empleadoId || v.fechaInicio !== anterior.fechaInicio || v.fechaFin !== anterior.fechaFin) {
        void this.calcularDias();
      }
    });
  }

  protected tono(i: Incidencia): Tono {
    const t = this.tipos().find((x) => x.tipoIncidenciaId === i.tipoIncidenciaId);
    return tonoDe(t ?? { nombre: i.tipo, clave: i.claveTipo });
  }

  protected tonoTipo(t: TipoIncidencia): Tono {
    return tonoDe(t);
  }

  protected abrirPanel(): void {
    this.errorForm.set(null);
    this.panelAbierto.set(true);
  }

  protected cerrarPanel(): void {
    this.panelAbierto.set(false);
  }

  protected elegirTipo(t: TipoIncidencia): void {
    this.form.controls.tipoIncidenciaId.setValue(t.tipoIncidenciaId);
  }

  protected moverCal(semanas: number): void {
    this.inicioCal.set(sumarDias(this.inicioCal(), semanas * 7));
    this.elegidaCalId.set(null);
  }

  protected calHoy(): void {
    this.inicioCal.set(lunesDe(hoyIso()));
  }

  protected alternarMenu(id: number, ev: Event): void {
    ev.stopPropagation();
    this.menuId.set(this.menuId() === id ? null : id);
  }

  protected elegirFiltro(f: Filtro): void {
    this.filtro.set(f);
    void this.cargar();
  }

  protected async registrar(): Promise<void> {
    const t = this.tipoElegido();
    const v = this.form.getRawValue();
    if (t?.requiereFolio && !v.folio.trim()) {
      this.errorForm.set(`Para ${t.nombre.toLowerCase()} captura el folio.`);
      return;
    }
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.enviando.set(true);
    this.errorForm.set(null);
    try {
      const r = await this.api.crearIncidencia({
        empleadoId: v.empleadoId,
        tipoIncidenciaId: v.tipoIncidenciaId,
        fechaInicio: v.fechaInicio,
        fechaFin: v.fechaFin,
        folio: v.folio.trim() || null,
        motivo: v.motivo.trim(),
      });
      this.avisos.ok(mensajeDe(r, 'Incidencia registrada.'));
      this.panelAbierto.set(false);
      this.form.patchValue({ folio: '', motivo: '' });
      this.form.markAsUntouched();
      await Promise.all([this.cargar(), this.cargarSaldo(v.empleadoId)]);
      void this.pendientes.refrescar();
    } catch (e) {
      this.errorForm.set(e instanceof UiApiError ? e.message : 'No se pudo registrar.');
    } finally {
      this.enviando.set(false);
    }
  }

  protected async aprobar(i: Incidencia): Promise<void> {
    await this.ejecutar(() => this.api.resolverIncidencia(i.incidenciaId, true, null), 'Incidencia aprobada.', i.empleadoId);
  }

  protected empezarRechazo(i: Incidencia): void {
    this.cancelandoId.set(null);
    this.rechazandoId.set(i.incidenciaId);
    this.textoAccion.set('');
  }

  protected async rechazar(i: Incidencia): Promise<void> {
    if (this.textoAccion().trim().length < 5) {
      this.avisos.info('Para rechazar, escribe el motivo (al menos 5 caracteres).');
      return;
    }
    await this.ejecutar(() => this.api.resolverIncidencia(i.incidenciaId, false, this.textoAccion().trim()), 'Incidencia rechazada.', i.empleadoId);
  }

  protected empezarCancelacion(i: Incidencia): void {
    this.menuId.set(null);
    this.rechazandoId.set(null);
    this.cancelandoId.set(i.incidenciaId);
    this.textoAccion.set('');
  }

  protected async cancelar(i: Incidencia): Promise<void> {
    if (this.textoAccion().trim().length < 5) {
      this.avisos.info('Escribe por qué se cancela (al menos 5 caracteres).');
      return;
    }
    await this.ejecutar(() => this.api.cancelarIncidencia(i.incidenciaId, this.textoAccion().trim()), 'Incidencia cancelada.', i.empleadoId);
  }

  protected cerrarAccion(): void {
    this.rechazandoId.set(null);
    this.cancelandoId.set(null);
  }

  protected alternarAjuste(): void {
    this.ajustando.update((v) => !v);
    this.ajusteDias.set('');
    this.ajusteMotivo.set('');
  }

  protected async guardarAjuste(): Promise<void> {
    const s = this.saldo();
    const dias = Number(this.ajusteDias());
    if (!s || !Number.isInteger(dias) || dias === 0 || Math.abs(dias) > 60) {
      this.avisos.info('Indica los días: entero de -60 a 60, distinto de 0.');
      return;
    }
    if (this.ajusteMotivo().trim().length < 5) {
      this.avisos.info('Escribe el motivo del ajuste (al menos 5 caracteres).');
      return;
    }
    this.enviando.set(true);
    try {
      const r = await this.api.ajustarVacaciones(s.empleadoId, dias, this.ajusteMotivo().trim());
      this.avisos.ok(mensajeDe(r));
      this.saldo.set(r.data ?? null);
      this.ajustando.set(false);
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.enviando.set(false);
    }
  }

  protected leerValor(e: Event): string {
    return (e.target as HTMLInputElement | HTMLTextAreaElement).value;
  }

  private async ejecutar(accion: () => Promise<{ messages?: string[] }>, porOmision: string, empleadoId: number): Promise<void> {
    this.enviando.set(true);
    try {
      const r = await accion();
      this.avisos.ok(r.messages?.[0] ?? porOmision);
      this.cerrarAccion();
      await this.cargar();
      if (this.saldo()?.empleadoId === empleadoId) {
        await this.cargarSaldo(empleadoId);
      }
      void this.pendientes.refrescar();
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.enviando.set(false);
    }
  }

  private async cargar(): Promise<void> {
    this.cargando.set(true);
    try {
      const f = this.filtro();
      const [lista, pendientes, todas] = await Promise.all([
        this.api.incidencias(f === 'TODAS' ? null : f),
        this.api.incidencias('SOLICITADA'),
        f === 'TODAS' ? Promise.resolve<Incidencia[] | null>(null) : this.api.incidencias(null),
      ]);
      this.lista.set(lista);
      this.porAprobar.set(pendientes);
      this.todasCal.set(todas ?? lista);
      void this.cargarSaldosPendientes(pendientes);
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.cargando.set(false);
    }
  }

  private async cargarCatalogos(): Promise<void> {
    try {
      const [tipos, empleados] = await Promise.all([this.api.tiposIncidencia(), this.panelApi.empleados(true)]);
      this.tipos.set(tipos.filter((t) => t.activo));
      this.empleados.set(empleados);
      void this.cargarSaldosPendientes(this.porAprobar());
    } catch (e) {
      this.avisos.error(e);
    }
  }

  /** Saldo de vacaciones de cada empleado con vacaciones por aprobar. */
  private async cargarSaldosPendientes(pendientes: Incidencia[]): Promise<void> {
    if (!this.aprueba()) {
      return;
    }
    const ids = [...new Set(pendientes.filter((i) => this.tono(i) === 'vac').map((i) => i.empleadoId))];
    const pares = await Promise.all(
      ids.map(async (id) => {
        try {
          return [id, await this.api.vacaciones(id)] as const;
        } catch {
          return null;
        }
      }),
    );
    const mapa: Record<number, Vacaciones> = {};
    for (const p of pares) {
      if (p) {
        mapa[p[0]] = p[1];
      }
    }
    this.saldos.set(mapa);
  }

  private async cargarSaldo(empleadoId: number): Promise<void> {
    this.ajustando.set(false);
    if (!empleadoId) {
      this.saldo.set(null);
      return;
    }
    try {
      this.saldo.set(await this.api.vacaciones(empleadoId));
    } catch {
      this.saldo.set(null);
    }
  }

  private async calcularDias(): Promise<void> {
    const v = this.form.getRawValue();
    if (!v.empleadoId || !v.fechaInicio || !v.fechaFin || v.fechaFin < v.fechaInicio) {
      this.dias.set(null);
      return;
    }
    try {
      this.dias.set(await this.api.diasLaborables(v.empleadoId, v.fechaInicio, v.fechaFin));
    } catch {
      this.dias.set(null);
    }
  }
}

function diasEntre(desde: string, hasta: string): number {
  const [a1, m1, d1] = desde.split('-').map(Number);
  const [a2, m2, d2] = hasta.split('-').map(Number);
  return Math.round((Date.UTC(a2, m2 - 1, d2) - Date.UTC(a1, m1 - 1, d1)) / 86_400_000);
}
