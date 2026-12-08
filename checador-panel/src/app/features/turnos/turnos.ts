import { RolesRotativos } from './roles/roles-rotativos';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { TIPOS_JORNADA, tipoJornada } from '../../core/ley/tipo-jornada';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { mensajeDe } from '../../core/api/api-http.service';
import { UiApiError } from '../../core/api/api.models';
import { ConfigApi } from '../../core/data/config.api';
import { EmpleadoApi } from '../../core/data/empleado.api';
import { DiaFestivo, JORNADA_MAX_POR_ANIO, TurnoRequest } from '../../core/models/config.models';
import { HorarioTipo, Turno } from '../../core/models/empleado.models';
import { Sucursal } from '../../core/models/panel.models';
import { AvisoService } from '../../core/ui/aviso.service';
import { hoyIso } from '../../core/ui/formato';
import { PanelLateral } from '../../shared/panel-lateral/panel-lateral';
import { ConsolaIcono } from '../consola/nucleo/consola-icono';

/** ISO 1 = lunes … 7 = domingo. */
const DIAS = [
  { n: 1, l: 'L', nombre: 'lunes' },
  { n: 2, l: 'M', nombre: 'martes' },
  { n: 3, l: 'M', nombre: 'miércoles' },
  { n: 4, l: 'J', nombre: 'jueves' },
  { n: 5, l: 'V', nombre: 'viernes' },
  { n: 6, l: 'S', nombre: 'sábado' },
  { n: 7, l: 'D', nombre: 'domingo' },
];

/** Nombres que pone el backend al cargar los festivos oficiales (art. 74 LFT). */
const OFICIALES = new Set([
  'Año Nuevo',
  'Aniversario de la Constitución',
  'Natalicio de Benito Juárez',
  'Día del Trabajo',
  'Día de la Independencia',
  'Transmisión del Poder Ejecutivo Federal',
  'Aniversario de la Revolución',
  'Navidad',
]);

const MES_CORTO = new Intl.DateTimeFormat('es-MX', { month: 'short' });
const DIA_SEMANA = new Intl.DateTimeFormat('es-MX', { weekday: 'long' });

interface FilaTurno {
  t: Turno;
  horario: string;
  tipo: string;
  flexible: boolean;
  /** El turno pasa del máximo diario de su tipo: lo que sobra es extra cada día. */
  pasaTope: boolean;
  dias: { n: number; l: string; nombre: string; on: boolean }[];
  comida: string;
  horas: string;
  aviso: string | null;
  personas: number | null;
  /** Tramos del horario en una barra de 24 h (dos si cruza la medianoche). */
  tramos: { izq: number; ancho: number }[];
  tono: 'diurna' | 'nocturna' | 'mixta';
  pctMax: number;
  barraClase: 'ok' | 'aviso' | 'alto';
  maxSemana: string;
}

type Pestana = 'TURNOS' | 'ROLES' | 'FESTIVOS';

function tramosDe(entrada: string, salida: string): { izq: number; ancho: number }[] {
  const a = (Number(entrada.slice(0, 2)) * 60 + Number(entrada.slice(3, 5))) / 1440;
  const b = (Number(salida.slice(0, 2)) * 60 + Number(salida.slice(3, 5))) / 1440;
  if (b > a) {
    return [{ izq: a * 100, ancho: (b - a) * 100 }];
  }
  return [
    { izq: a * 100, ancho: (1 - a) * 100 },
    { izq: 0, ancho: b * 100 },
  ].filter((t) => t.ancho > 0);
}

interface FilaFestivo {
  f: DiaFestivo;
  dia: number;
  mes: string;
  diaSemana: string;
  origen: string;
  oficial: boolean;
  pasado: boolean;
}

/** Máximo semanal vigente en una fecha y el siguiente cambio de la ley. */
function topes(fecha: string): { vigente: number; siguiente: { desde: string; horas: number } | null } {
  let vigente = JORNADA_MAX_POR_ANIO[0].horas;
  let siguiente: { desde: string; horas: number } | null = null;
  for (const p of JORNADA_MAX_POR_ANIO) {
    if (p.desde <= fecha) {
      vigente = p.horas;
    } else if (!siguiente) {
      siguiente = p;
    }
  }
  return { vigente, siguiente };
}

function textoHoras(h: number): string {
  return `${Number.isInteger(h) ? h : h.toFixed(1)} h`;
}

/** "2027-01-01" → "1 ene 2027". */
function fechaCorta(iso: string): string {
  const [a, m, d] = iso.split('-').map(Number);
  return `${d} ${MES_CORTO.format(new Date(a, m - 1, d)).replace('.', '')} ${a}`;
}

@Component({
  selector: 'app-turnos',
  imports: [ReactiveFormsModule, PanelLateral, ConsolaIcono, RolesRotativos],
  templateUrl: './turnos.html',
  styleUrl: './turnos.scss',
})
export class TurnosPagina implements OnInit {
  private readonly api = inject(ConfigApi);
  private readonly empleadoApi = inject(EmpleadoApi);
  private readonly avisos = inject(AvisoService);
  private readonly fb = inject(FormBuilder).nonNullable;

  protected readonly DIAS = DIAS;
  protected readonly hoy = hoyIso();
  private readonly tope = topes(this.hoy);

  protected readonly pestana = signal<Pestana>('TURNOS');
  protected readonly panelTurno = signal(false);
  protected readonly panelFestivo = signal(false);

  // ---------- Turnos ----------
  protected readonly turnos = signal<Turno[]>([]);
  protected readonly personasPorTurno = signal<Map<number, number> | null>(null);
  protected readonly cargando = signal(true);
  protected readonly verInactivos = signal(false);

  protected readonly filas = computed<FilaTurno[]>(() => {
    const personas = this.personasPorTurno();
    return this.turnos()
      .filter((t) => this.verInactivos() || t.activo)
      .map((t) => ({
        t,
        horario: esFlexible(t)
          ? (t.horario ?? 'Flexible').replace(/^flexible /, 'Flexible · ')
          : t.horaEntrada.slice(0, 5) === t.horaSalida.slice(0, 5)
            ? `24 h desde las ${t.horaEntrada.slice(0, 5)}`
            : `${t.horaEntrada.slice(0, 5)}–${t.horaSalida.slice(0, 5)}${t.cruzaMedianoche ? ' (+1 día)' : ''}`,
        tipo: esFlexible(t) ? 'Flexible' : (TIPOS_JORNADA[t.tipoJornada]?.etiqueta ?? ''),
        flexible: esFlexible(t),
        pasaTope: t.horarioTipo !== 'SEMANA' && t.minutosJornadaDia > t.maxMinutosDia,
        dias: DIAS.map((d) => ({ ...d, on: t.diasLaborables.includes(d.n) })),
        comida: `${t.comidaMin ? (t.comidaModo === 'CHECADA' ? 'comida checada ' : '') + t.comidaMin + ' min' : 'sin comida'}`
          + (esFlexible(t) ? '' : ` · ${t.toleranciaMin} min`),
        horas: textoHoras(Number(t.horasSemana)),
        aviso:
          this.tope.siguiente && Number(t.horasSemana) > this.tope.siguiente.horas
            ? `pasa de ${this.tope.siguiente.horas} h en ${this.tope.siguiente.desde.slice(0, 4)}`
            : null,
        personas: personas ? (personas.get(t.turnoId) ?? 0) : null,
        // Por semana no hay horario: la barra queda vacía. Por día: del inicio del rango a la salida más tardía.
        tramos: t.horarioTipo === 'SEMANA' ? [] : tramosDe(t.horaEntrada, t.horaSalida),
        tono: (t.tipoJornada ?? 'DIURNA').toLowerCase() as FilaTurno['tono'],
        pctMax: Math.min(100, Math.round((Number(t.horasSemana) / this.tope.vigente) * 100)),
        barraClase:
          Number(t.horasSemana) > this.tope.vigente
            ? 'alto'
            : (this.tope.siguiente && Number(t.horasSemana) > this.tope.siguiente.horas) || Number(t.horasSemana) >= this.tope.vigente
              ? 'aviso'
              : 'ok',
        maxSemana: textoHoras(this.tope.vigente),
      }));
  });

  protected readonly inactivos = computed(() => this.turnos().filter((t) => !t.activo).length);
  protected readonly activos = computed(() => this.turnos().filter((t) => t.activo).length);
  protected readonly horas = ['0', '6', '12', '18', '24'];

  // ---------- Formulario de turno ----------
  /** null = nuevo turno. */
  protected readonly editando = signal<Turno | null>(null);
  protected readonly dias = signal<number[]>([1, 2, 3, 4, 5]);
  protected readonly guardando = signal(false);
  protected readonly errorForm = signal<string | null>(null);
  protected readonly erroresCampo = signal<Record<string, string>>({});
  protected readonly avisoLey = signal<string | null>(null);

  protected readonly form = this.fb.group({
    nombre: ['', [Validators.required, Validators.maxLength(80)]],
    horaEntrada: ['09:00', Validators.required],
    horaSalida: ['18:00', Validators.required],
    comidaMin: [60, [Validators.required, Validators.min(0), Validators.max(240)]],
    toleranciaMin: [10, [Validators.required, Validators.min(0), Validators.max(120)]],
    comidaModo: ['FIJA' as 'FIJA' | 'CHECADA'],
    comidaToleranciaMin: [10, [Validators.required, Validators.min(0), Validators.max(60)]],
    comidaDesde: ['13:00'],
    comidaHasta: ['16:00'],
    horarioTipo: ['FIJO' as HorarioTipo],
    entradaHasta: ['10:00'],
    horasDia: [8, [Validators.min(1), Validators.max(16)]],
    horasSemana: [46, [Validators.min(1), Validators.max(72)]],
  });

  protected readonly TIPOS_HORARIO: { id: HorarioTipo; titulo: string; texto: string }[] = [
    { id: 'FIJO', titulo: 'Fijo', texto: 'Entrada y salida a una hora.' },
    { id: 'DIA', titulo: 'Por día', texto: 'Horas al día, entra dentro de un rango.' },
    { id: 'SEMANA', titulo: 'Por semana', texto: 'Horas a la semana, sin hora fija.' },
  ];

  /** Valores del formulario como signal, para la vista previa de horas. */
  private readonly valores = signal(this.form.getRawValue());

  protected readonly vista = computed(() => {
    const v = this.valores();
    const comida = Number(v.comidaMin) || 0;
    const porSemana = v.horarioTipo === 'SEMANA';
    const porDia = v.horarioTipo === 'DIA';
    let ent = this.minutosDe(v.horaEntrada);
    let sal = this.minutosDe(v.horaSalida);
    if (porDia) {
      // Salida más tardía: entra al final del rango y trabaja sus horas más la comida.
      const hasta = this.minutosDe(v.entradaHasta);
      sal = hasta === null ? null : (hasta + Math.round((Number(v.horasDia) || 0) * 60) + comida) % (24 * 60);
    } else if (porSemana) {
      ent = 6 * 60;
      sal = 22 * 60;
    }
    if (ent === null || sal === null) {
      return null;
    }
    let bruto = sal - ent;
    const cruza = bruto <= 0;
    if (cruza) {
      bruto += 24 * 60;
    }
    const minutosDia = porSemana ? 0 : porDia ? Math.round((Number(v.horasDia) || 0) * 60) : bruto - comida;
    const horasSemana = porSemana ? Number(v.horasSemana) || 0 : (minutosDia * this.dias().length) / 60;
    const tipo = tipoJornada(ent, sal);
    const ley = TIPOS_JORNADA[tipo];
    const sobra = minutosDia - ley.maxMinutos;
    const { vigente, siguiente } = this.tope;
    return {
      cruza,
      es24: bruto === 24 * 60,
      tipo,
      tipoEtiqueta: ley.etiqueta,
      tipoIcono: ley.icono,
      maxDia: textoHoras(ley.maxMinutos / 60),
      porSemana,
      porDia,
      rangoInvalido: porDia && (this.minutosDe(v.entradaHasta) ?? 0) < (this.minutosDe(v.horaEntrada) ?? 0),
      sobraDia: sobra > 0 && minutosDia > 0 ? sobra : 0,
      jornadaDia: porSemana ? 'Libre' : minutosDia > 0 ? textoHoras(minutosDia / 60) : '—',
      horasSemana: horasSemana > 0 ? textoHoras(horasSemana) : '—',
      vigente,
      anioVigente: this.hoy.slice(0, 4),
      excede: horasSemana > vigente,
      comidaInvalida: !porSemana && minutosDia <= 0,
      sinDescanso: this.dias().length === 7,
      siguiente:
        siguiente && horasSemana > siguiente.horas && horasSemana <= vigente
          ? `A partir del ${fechaCorta(siguiente.desde)} el máximo baja a ${siguiente.horas} h: este turno tendrá que ajustarse antes de esa fecha.`
          : null,
    };
  });

  protected readonly puedeGuardar = computed(() => {
    const v = this.vista();
    return !!v && !v.excede && !v.comidaInvalida && !v.rangoInvalido && !v.sinDescanso && this.dias().length > 0
      && !this.guardando();
  });

  // ---------- Festivos ----------
  protected readonly anios = [Number(this.hoy.slice(0, 4)) - 1, Number(this.hoy.slice(0, 4)), Number(this.hoy.slice(0, 4)) + 1];
  protected readonly anio = signal(Number(this.hoy.slice(0, 4)));
  protected readonly festivos = signal<DiaFestivo[]>([]);
  protected readonly sucursales = signal<Sucursal[]>([]);
  protected readonly cargandoFestivos = signal(true);
  protected readonly cargandoOficiales = signal(false);

  protected readonly filasFestivos = computed<FilaFestivo[]>(() => {
    const nombres = new Map(this.sucursales().map((s) => [s.sucursalId, s.nombre]));
    return [...this.festivos()]
      .sort((a, b) => a.fecha.localeCompare(b.fecha))
      .map((f) => {
        const [a, m, d] = f.fecha.split('-').map(Number);
        const fecha = new Date(a, m - 1, d);
        const oficial = f.sucursalId === null && OFICIALES.has(f.descripcion);
        return {
          f,
          dia: d,
          mes: MES_CORTO.format(fecha).replace('.', ''),
          diaSemana: DIA_SEMANA.format(fecha),
          oficial,
          origen: oficial
            ? 'Oficial · art. 74 LFT'
            : `De la empresa · ${f.sucursalId === null ? 'todas las sucursales' : (nombres.get(f.sucursalId) ?? 'una sucursal')}`,
          pasado: f.fecha < this.hoy,
        };
      });
  });

  protected readonly proximo = computed(() => {
    const f = this.filasFestivos().find((x) => x.f.fecha >= this.hoy);
    if (!f) {
      return null;
    }
    const [a, m, d] = f.f.fecha.split('-').map(Number);
    const [ha, hm, hd] = this.hoy.split('-').map(Number);
    const dias = Math.round((Date.UTC(a, m - 1, d) - Date.UTC(ha, hm - 1, hd)) / 86_400_000);
    return { fila: f, dias };
  });

  protected readonly conteoFestivos = computed(() => {
    const l = this.filasFestivos();
    const oficiales = l.filter((f) => f.oficial).length;
    return { total: l.length, oficiales, empresa: l.length - oficiales };
  });

  protected readonly faltanOficiales = computed(
    () => !this.cargandoFestivos() && !this.filasFestivos().some((f) => f.oficial),
  );

  protected readonly guardandoFestivo = signal(false);
  protected readonly errorFestivo = signal<string | null>(null);
  protected readonly formFestivo = this.fb.group({
    fecha: ['', Validators.required],
    descripcion: ['', [Validators.required, Validators.maxLength(160)]],
    sucursalId: [0],
  });

  ngOnInit(): void {
    this.form.valueChanges.subscribe(() => this.valores.set(this.form.getRawValue()));
    void this.cargarTurnos();
    void this.cargarFestivos();
    void this.api.sucursales().then((s) => this.sucursales.set(s.filter((x) => x.activo))).catch(() => undefined);
  }

  // ================= Turnos =================

  private async cargarTurnos(): Promise<void> {
    this.cargando.set(true);
    try {
      this.turnos.set(await this.api.turnos());
    } catch (err) {
      this.avisos.error(err);
    } finally {
      this.cargando.set(false);
    }
    void this.contarPersonas();
  }

  /** Cuántos empleados activos tienen hoy cada turno (la empresa es chica: una consulta por empleado). */
  private async contarPersonas(): Promise<void> {
    try {
      const empleados = await this.empleadoApi.buscar(undefined, true);
      const historiales = await Promise.all(empleados.map((e) => this.empleadoApi.historialTurnos(e.empleadoId)));
      const mapa = new Map<number, number>();
      for (const h of historiales) {
        const actual = h.find((a) => a.vigenteHoy);
        if (actual && actual.turnoId !== null) {
          mapa.set(actual.turnoId, (mapa.get(actual.turnoId) ?? 0) + 1);
        }
      }
      this.personasPorTurno.set(mapa);
    } catch {
      this.personasPorTurno.set(null);
    }
  }

  protected nuevo(): void {
    this.editando.set(null);
    this.form.reset({ nombre: '', horaEntrada: '09:00', horaSalida: '18:00', comidaMin: 60, toleranciaMin: 10,
      comidaModo: 'FIJA', comidaToleranciaMin: 10, comidaDesde: '13:00', comidaHasta: '16:00',
      horarioTipo: 'FIJO', entradaHasta: '10:00', horasDia: 8, horasSemana: this.tope.vigente });
    this.dias.set([1, 2, 3, 4, 5]);
    this.limpiarMensajes();
    this.panelTurno.set(true);
    this.enfocarFormulario();
  }

  protected cerrarTurno(): void {
    this.panelTurno.set(false);
  }

  protected editar(t: Turno): void {
    this.editando.set(t);
    this.form.reset({
      nombre: t.nombre,
      horaEntrada: t.horaEntrada.slice(0, 5),
      horaSalida: t.horaSalida.slice(0, 5),
      comidaMin: t.comidaMin,
      toleranciaMin: t.toleranciaMin,
      comidaModo: t.comidaModo ?? 'FIJA',
      comidaToleranciaMin: t.comidaToleranciaMin ?? 10,
      comidaDesde: t.comidaDesde?.slice(0, 5) ?? '13:00',
      comidaHasta: t.comidaHasta?.slice(0, 5) ?? '16:00',
      horarioTipo: t.horarioTipo ?? 'FIJO',
      entradaHasta: t.entradaHasta?.slice(0, 5) ?? '10:00',
      horasDia: t.minutosDia ? t.minutosDia / 60 : 8,
      horasSemana: t.minutosSemana ? t.minutosSemana / 60 : this.tope.vigente,
    });
    this.dias.set([...t.diasLaborables].sort());
    this.limpiarMensajes();
    this.panelTurno.set(true);
    this.enfocarFormulario();
  }

  protected elegirHorario(tipo: HorarioTipo): void {
    this.form.controls.horarioTipo.setValue(tipo);
  }

  protected elegirComida(modo: 'FIJA' | 'CHECADA'): void {
    this.form.controls.comidaModo.setValue(modo);
  }

  protected alternarDia(n: number): void {
    this.dias.update((l) => (l.includes(n) ? l.filter((x) => x !== n) : [...l, n].sort()));
  }

  protected diaActivo(n: number): boolean {
    return this.dias().includes(n);
  }

  protected async guardar(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    if (!this.puedeGuardar()) {
      return;
    }
    const v = this.form.getRawValue();
    const body: TurnoRequest = {
      nombre: v.nombre.trim(),
      horaEntrada: v.horaEntrada,
      horaSalida: v.horaSalida,
      comidaMin: Number(v.comidaMin),
      toleranciaMin: Number(v.toleranciaMin),
      diasLaborables: this.dias(),
      comidaModo: v.comidaModo,
      comidaToleranciaMin: Number(v.comidaToleranciaMin),
      comidaDesde: v.comidaDesde || null,
      comidaHasta: v.comidaHasta || null,
      horarioTipo: v.horarioTipo,
      entradaHasta: v.horarioTipo === 'DIA' ? v.entradaHasta : null,
      minutosDia: v.horarioTipo === 'DIA' ? Math.round(Number(v.horasDia) * 60) : null,
      minutosSemana: v.horarioTipo === 'SEMANA' ? Math.round(Number(v.horasSemana) * 60) : null,
    };
    this.guardando.set(true);
    this.limpiarMensajes();
    try {
      const actual = this.editando();
      const r = actual ? await this.api.actualizarTurno(actual.turnoId, body) : await this.api.crearTurno(body);
      this.avisos.ok(mensajeDe(r, actual ? 'Turno actualizado.' : 'Turno registrado.'));
      // El segundo mensaje, si viene, es el aviso del siguiente cambio de la LFT.
      this.avisoLey.set(r.messages?.[1] ?? null);
      const guardado = r.data!;
      this.turnos.update((l) => {
        const i = l.findIndex((t) => t.turnoId === guardado.turnoId);
        return i >= 0 ? l.map((t) => (t.turnoId === guardado.turnoId ? guardado : t)) : [...l, guardado];
      });
      this.editando.set(guardado);
    } catch (err) {
      if (err instanceof UiApiError) {
        this.errorForm.set(err.message);
        this.erroresCampo.set(err.fieldErrors);
      } else {
        this.avisos.error(err);
      }
    } finally {
      this.guardando.set(false);
    }
  }

  protected async cambiarEstado(t: Turno): Promise<void> {
    if (t.activo && !confirm(`¿Desactivar el turno "${t.nombre}"? Ya no se podrá asignar a nadie; quien lo tenga lo conserva.`)) {
      return;
    }
    try {
      const r = await this.api.estadoTurno(t.turnoId, !t.activo);
      this.avisos.ok(mensajeDe(r));
      this.turnos.update((l) => l.map((x) => (x.turnoId === t.turnoId ? r.data! : x)));
      if (this.editando()?.turnoId === t.turnoId) {
        this.editando.set(r.data!);
      }
    } catch (err) {
      this.avisos.error(err);
    }
  }

  protected tieneError(campo: 'nombre' | 'horaEntrada' | 'horaSalida' | 'comidaMin' | 'toleranciaMin'): boolean {
    const c = this.form.controls[campo];
    return c.invalid && c.touched;
  }

  private limpiarMensajes(): void {
    this.errorForm.set(null);
    this.erroresCampo.set({});
    this.avisoLey.set(null);
  }

  private enfocarFormulario(): void {
    setTimeout(() => document.getElementById('t-nombre')?.focus(), 60);
  }

  private minutosDe(hhmm: string): number | null {
    const m = /^(\d{1,2}):(\d{2})/.exec(hhmm ?? '');
    return m ? Number(m[1]) * 60 + Number(m[2]) : null;
  }

  // ================= Festivos =================

  protected leerValor(e: Event): string {
    return (e.target as HTMLSelectElement).value;
  }

  protected cambiarAnio(valor: string): void {
    this.anio.set(Number(valor));
    void this.cargarFestivos();
  }

  protected moverAnio(paso: number): void {
    this.cambiarAnio(String(this.anio() + paso));
  }

  private async cargarFestivos(): Promise<void> {
    this.cargandoFestivos.set(true);
    try {
      this.festivos.set(await this.api.festivos(this.anio()));
    } catch (err) {
      this.avisos.error(err);
    } finally {
      this.cargandoFestivos.set(false);
    }
  }

  protected async cargarOficiales(): Promise<void> {
    this.cargandoOficiales.set(true);
    try {
      const r = await this.api.cargarOficiales(this.anio());
      const n = r.data?.length ?? 0;
      this.avisos.ok(n ? mensajeDe(r, `Se agregaron ${n} días oficiales.`) : 'Los días oficiales de ese año ya estaban cargados.');
      await this.cargarFestivos();
    } catch (err) {
      this.avisos.error(err);
    } finally {
      this.cargandoOficiales.set(false);
    }
  }

  protected abrirFestivo(): void {
    this.formFestivo.reset({ fecha: '', descripcion: '', sucursalId: 0 });
    this.errorFestivo.set(null);
    this.panelFestivo.set(true);
  }

  protected cerrarFestivo(): void {
    this.panelFestivo.set(false);
  }

  protected async guardarFestivo(): Promise<void> {
    if (this.formFestivo.invalid) {
      this.formFestivo.markAllAsTouched();
      return;
    }
    const v = this.formFestivo.getRawValue();
    this.guardandoFestivo.set(true);
    this.errorFestivo.set(null);
    try {
      const r = await this.api.crearFestivo({
        fecha: v.fecha,
        descripcion: v.descripcion.trim(),
        sucursalId: Number(v.sucursalId) || null,
      });
      this.avisos.ok(mensajeDe(r, 'Día festivo agregado.'));
      this.panelFestivo.set(false);
      if (v.fecha.startsWith(String(this.anio()))) {
        await this.cargarFestivos();
      } else {
        this.cambiarAnio(v.fecha.slice(0, 4));
      }
    } catch (err) {
      if (err instanceof UiApiError) {
        this.errorFestivo.set(err.message);
      } else {
        this.avisos.error(err);
      }
    } finally {
      this.guardandoFestivo.set(false);
    }
  }

  protected async quitarFestivo(fila: FilaFestivo): Promise<void> {
    const aviso = fila.pasado ? ' Ese día ya pasó: si cambia el cálculo, recalcula esas jornadas en Configuración.' : '';
    if (!confirm(`¿Quitar "${fila.f.descripcion}" (${fila.dia} ${fila.mes})?${aviso}`)) {
      return;
    }
    try {
      const r = await this.api.eliminarFestivo(fila.f.diaFestivoId);
      this.avisos.ok(mensajeDe(r, 'Día festivo quitado.'));
      this.festivos.update((l) => l.filter((x) => x.diaFestivoId !== fila.f.diaFestivoId));
    } catch (err) {
      this.avisos.error(err);
    }
  }

  protected festivoInvalido(campo: 'fecha' | 'descripcion'): boolean {
    const c = this.formFestivo.controls[campo];
    return c.invalid && c.touched;
  }
}

/** Turno con horario flexible (por día o por semana). */
function esFlexible(t: Turno): boolean {
  return t.horarioTipo === 'DIA' || t.horarioTipo === 'SEMANA';
}
