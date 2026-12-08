import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { mensajeDe } from '../../core/api/api-http.service';
import { AuthService } from '../../core/auth/auth.service';
import { JornadaApi } from '../../core/data/jornada.api';
import { PanelApi } from '../../core/data/panel.api';
import { PendientesService } from '../../core/data/pendientes.service';
import { JornadaDia, LimitesLft, Semana } from '../../core/models/jornada.models';
import { Alerta } from '../../core/models/panel.models';
import { AvisoService } from '../../core/ui/aviso.service';
import { claseAlerta, cuandoAlerta, TITULO_ALERTA } from '../../core/ui/etiquetas';
import { diaCorto, diaMes, duracion, hm, hoyIso, lunesDe, sumarDias } from '../../core/ui/formato';
import { ConsolaIcono } from '../consola/nucleo/consola-icono';
import { ExtraPorAprobar } from './extra/extra-por-aprobar';
import { ApiHttpService } from '../../core/api/api-http.service';

type Pestana = 'SEMANA' | 'ALERTAS' | 'EXTRA';
type Filtro = 'TODOS' | 'TOPE' | 'FALTAS';
type Orden = 'TOPE' | 'NOMBRE' | 'FALTAS';

interface Celda {
  fecha: string;
  valor: string;
  nota: string;
  clase: 'ok' | 'aviso' | 'error' | 'info' | 'descanso' | 'hoy' | 'vacia';
  esHoy: boolean;
  /** Texto extra para el globo (por ejemplo, la comida del día). */
  detalle?: string;
}

interface Fila {
  id: number;
  nombre: string;
  numero: string;
  celdas: Celda[];
  extra: string;
  extraClase: string;
  barraAncho: string;
  barraClase: string;
  tope: string;
  pct: number;
  faltas: number;
}

interface Barra {
  dia: string;
  ordinarioPct: number;
  extraPct: number;
  texto: string;
  incidencia: boolean;
}

const ORDENES: { id: Orden; texto: string }[] = [
  { id: 'TOPE', texto: 'Más cerca del tope' },
  { id: 'NOMBRE', texto: 'Nombre' },
  { id: 'FALTAS', texto: 'Más faltas' },
];

@Component({
  selector: 'app-jornadas',
  imports: [ConsolaIcono, ExtraPorAprobar],
  templateUrl: './jornadas.html',
  styleUrl: './jornadas.scss',
})
export class JornadasPagina implements OnInit {
  private readonly jornadaApi = inject(JornadaApi);
  private readonly panelApi = inject(PanelApi);
  private readonly avisos = inject(AvisoService);
  private readonly pendientes = inject(PendientesService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  protected readonly auth = inject(AuthService);
  private readonly http = inject(ApiHttpService);

  /** La empresa pide aprobar la extra (muestra la pestaña "Extra por aprobar"). */
  protected readonly conAprobacionExtra = signal(false);
  protected readonly nExtraPorAprobar = signal(0);

  protected readonly ordenes = ORDENES;

  protected readonly pestana = signal<Pestana>('SEMANA');
  protected readonly lunes = signal(lunesDe(hoyIso()));
  protected readonly semanas = signal<Semana[]>([]);
  protected readonly cargando = signal(true);
  protected readonly seleccionadoId = signal<number | null>(null);
  protected readonly filtro = signal<Filtro>('TODOS');
  protected readonly orden = signal<Orden>('TOPE');
  protected readonly masAbierto = signal(false);
  protected readonly alertas = signal<Alerta[]>([]);
  protected readonly verTodasAlertas = signal(false);
  protected readonly atendiendoId = signal<number | null>(null);
  protected readonly nota = signal('');
  protected readonly enviando = signal(false);
  /** Alertas abiertas, para la pestaña y el panel aunque se vean también las atendidas. */
  private readonly abiertas = signal<Alerta[]>([]);

  protected readonly dias = computed(() => {
    const l = this.lunes();
    return [0, 1, 2, 3, 4, 5, 6].map((i) => sumarDias(l, i));
  });

  protected readonly cabecerasDias = computed(() => {
    const hoy = hoyIso();
    return this.dias().map((f) => ({ fecha: f, texto: diaCorto(f), esHoy: f === hoy }));
  });

  protected readonly esSemanaActual = computed(() => this.lunes() === lunesDe(hoyIso()));
  protected readonly esFutura = computed(() => this.lunes() >= lunesDe(hoyIso()));

  protected readonly rango = computed(() => {
    const r = `${diaMes(this.lunes())} – ${diaMes(sumarDias(this.lunes(), 6))}`;
    return this.esSemanaActual() ? `Esta semana · ${r}` : r;
  });

  protected readonly limites = computed<LimitesLft | null>(() => this.semanas()[0]?.limites ?? null);

  protected readonly notaLimites = computed(() => {
    const l = this.limites();
    if (!l) {
      return '';
    }
    return `${Number(l.jornadaMaxSemanal)} h ordinarias · extra al doble hasta ${Number(l.extraMaxSemanal)} h a la semana `
      + `(${Number(l.extraMaxHorasDia)} h al día, ${l.extraMaxDiasSemana} días) · al triple hasta ${Number(l.excedenteMaxSemanal)} h más`;
  });

  private readonly todas = computed<Fila[]>(() => {
    const dias = this.dias();
    const hoy = hoyIso();
    return this.semanas().map((s) => aFila(s, dias, hoy));
  });

  protected readonly conteos = computed(() => {
    const f = this.todas();
    return { TODOS: f.length, TOPE: f.filter((x) => x.pct >= 80).length, FALTAS: f.filter((x) => x.faltas > 0).length };
  });

  protected readonly filas = computed<Fila[]>(() => {
    const f = this.filtro();
    const o = this.orden();
    const lista = this.todas().filter((x) => f === 'TODOS' || (f === 'TOPE' ? x.pct >= 80 : x.faltas > 0));
    return [...lista].sort((a, b) => {
      if (o === 'NOMBRE') {
        return a.nombre.localeCompare(b.nombre, 'es');
      }
      if (o === 'FALTAS') {
        return b.faltas - a.faltas || b.pct - a.pct || a.nombre.localeCompare(b.nombre, 'es');
      }
      return b.pct - a.pct || a.nombre.localeCompare(b.nombre, 'es');
    });
  });

  /** Empleado del panel: el elegido o, si no, el más cerca del tope. */
  private readonly semanaElegida = computed(() => {
    const lista = this.semanas();
    const id = this.seleccionadoId();
    return lista.find((x) => x.empleadoId === id) ?? [...lista].sort((a, b) => b.porcentajeTopeExtra - a.porcentajeTopeExtra)[0] ?? null;
  });

  protected readonly elegidoId = computed(() => this.semanaElegida()?.empleadoId ?? null);

  protected readonly detalle = computed(() => {
    const s = this.semanaElegida();
    if (!s) {
      return null;
    }
    const porFecha = new Map(s.dias.map((d) => [d.fecha, d]));
    const maxMin = Math.max(
      Number(s.limites.jornadaTotalMaxDia || 12) * 60,
      ...s.dias.map((d) => d.minutosTrabajados),
    );
    const barras: Barra[] = this.dias().map((f) => {
      const d = porFecha.get(f);
      const extra = d ? Math.min(d.minutosExtra, d.minutosTrabajados) : 0;
      const ord = d ? Math.max(0, d.minutosTrabajados - extra) : 0;
      return {
        dia: diaCorto(f).slice(0, 1).toUpperCase(),
        ordinarioPct: Math.round((ord / maxMin) * 100),
        extraPct: Math.round((extra / maxMin) * 100),
        texto: d ? `${diaCorto(f)}: ${hm(d.minutosTrabajados)}${extra > 0 ? `, ${hm(extra)} extra` : ''}` : `${diaCorto(f)}: sin datos`,
        incidencia: d?.estado === 'INCIDENCIA',
      };
    });
    const alertasAbiertas = this.abiertas().filter((a) => a.empleadoId === s.empleadoId).length;
    return {
      nombre: s.nombre,
      numero: s.numeroEmpleado,
      alertasAbiertas,
      barras,
      datos: [
        { k: 'Trabajadas', v: hm(s.minutosTrabajados), clase: '' },
        // Horario flexible por semana: cuánto lleva contra su meta (solo informativo).
        ...(s.minutosMetaSemana
          ? [{
              k: `Meta semanal (${hm(s.minutosMetaSemana)})`,
              v: s.minutosFaltantes ? `faltan ${hm(s.minutosFaltantes)}` : 'cumplida',
              clase: s.minutosFaltantes ? 'aviso' : '',
            }]
          : []),
        { k: 'Ordinarias', v: hm(s.minutosOrdinarios), clase: '' },
        { k: 'Extra al doble', v: hm(s.minutosExtraDobles), clase: s.minutosExtraDobles > 0 ? 'aviso' : '' },
        { k: 'Extra al triple', v: hm(s.minutosExtraTriples), clase: s.minutosExtraTriples > 0 ? 'error' : '' },
        {
          k: 'Días con extra',
          v: `${s.diasConExtra} de ${s.limites.extraMaxDiasSemana}`,
          clase: s.diasConExtra > s.limites.extraMaxDiasSemana ? 'error' : s.diasConExtra > 0 ? 'aviso' : '',
        },
        { k: 'Fuera de ley', v: hm(s.minutosExtraFueraDeLey), clase: s.minutosExtraFueraDeLey > 0 ? 'error' : '' },
        { k: 'Faltas', v: String(s.faltas), clase: s.faltas > 0 ? 'error' : '' },
        { k: 'Retardos', v: String(s.retardos), clase: s.retardos > 0 ? 'aviso' : '' },
        { k: 'Descanso o festivo trabajado', v: hm(s.minutosDescansoTrabajado), clase: '' },
      ],
      tope: Number(s.limites.extraMaxSemanal),
    };
  });

  protected readonly nAbiertas = computed(() => this.abiertas().length);

  protected readonly alertasVista = computed(() =>
    this.alertas()
      .map((a) => {
        const clase = claseAlerta(a.tipo);
        const conBarra = a.valor != null && a.limite != null && Number(a.limite) > 0;
        const pct = conBarra ? Math.min(100, Math.round((Number(a.valor) / Number(a.limite)) * 100)) : 0;
        return {
          a,
          titulo: TITULO_ALERTA[a.tipo],
          clase,
          cuando: cuandoAlerta(a.fechaReferencia, a.semanal),
          abierta: a.estado === 'ABIERTA',
          estadoTexto: a.estado === 'ABIERTA' ? '' : a.estado === 'ATENDIDA' ? 'Atendida' : 'Ya no aplica',
          conBarra,
          pct,
          valorTexto: conBarra ? valorAlerta(Number(a.valor), a.tipo) : '',
          limiteTexto: conBarra ? valorAlerta(Number(a.limite), a.tipo) : '',
        };
      })
      .sort((x, y) => Number(y.abierta) - Number(x.abierta) || (x.clase === y.clase ? 0 : x.clase === 'error' ? -1 : 1)),
  );

  ngOnInit(): void {
    const q = this.route.snapshot.queryParamMap;
    if (q.get('vista') === 'alertas' || q.get('bandeja') === 'alertas') {
      this.pestana.set('ALERTAS');
    }
    void this.cargar();
    void this.cargarAlertas();
    void this.cargarAprobacionExtra(q.get('vista') === 'extra');
  }

  private async cargarAprobacionExtra(abrir: boolean): Promise<void> {
    try {
      const c = await this.http.get<{ requiereAprobacion: boolean }>('/api/horas-extra/configuracion');
      this.conAprobacionExtra.set(c.requiereAprobacion);
      if (c.requiereAprobacion && abrir) {
        this.pestana.set('EXTRA');
      }
    } catch {
      this.conAprobacionExtra.set(false);
    }
  }

  protected moverSemana(semanas: number): void {
    if (semanas > 0 && this.esFutura()) {
      return;
    }
    this.lunes.set(sumarDias(this.lunes(), semanas * 7));
    void this.cargar();
  }

  protected irAHoy(): void {
    this.lunes.set(lunesDe(hoyIso()));
    void this.cargar();
  }

  protected seleccionar(id: number): void {
    this.seleccionadoId.set(id);
  }

  protected elegirOrden(e: Event): void {
    this.orden.set((e.target as HTMLSelectElement).value as Orden);
  }

  protected alternarAlertas(todas: boolean): void {
    this.verTodasAlertas.set(todas);
    void this.cargarAlertas();
  }

  /** Desde una alerta: abre su semana en la pestaña Semana con el empleado elegido. */
  protected verSemana(a: Alerta): void {
    this.seleccionadoId.set(a.empleadoId);
    this.pestana.set('SEMANA');
    const lunes = lunesDe(a.fechaReferencia);
    if (lunes !== this.lunes()) {
      this.lunes.set(lunes);
      void this.cargar();
    }
  }

  /** Sin salida: abre Checadas en ese día para agregarla. */
  protected agregarSalida(a: Alerta): void {
    void this.router.navigate(['/checadas'], { queryParams: { fecha: a.fechaReferencia } });
  }

  protected empezarAtender(a: Alerta): void {
    this.atendiendoId.set(a.alertaId);
    this.nota.set('');
  }

  protected cancelarAtender(): void {
    this.atendiendoId.set(null);
  }

  protected async atender(a: Alerta): Promise<void> {
    const nota = this.nota().trim();
    if (nota.length < 5) {
      this.avisos.info('Escribe qué se hizo (al menos 5 caracteres).');
      return;
    }
    this.enviando.set(true);
    try {
      const r = await this.panelApi.atenderAlerta(a.alertaId, nota);
      this.avisos.ok(mensajeDe(r, 'Alerta atendida.'));
      this.atendiendoId.set(null);
      await this.cargarAlertas();
      void this.pendientes.refrescar();
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.enviando.set(false);
    }
  }

  protected async recalcular(): Promise<void> {
    this.masAbierto.set(false);
    this.enviando.set(true);
    try {
      const r = await this.jornadaApi.recalcular(this.lunes(), sumarDias(this.lunes(), 6));
      this.avisos.ok(mensajeDe(r));
      await Promise.all([this.cargar(), this.cargarAlertas()]);
      void this.pendientes.refrescar();
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.enviando.set(false);
    }
  }

  protected leerValor(e: Event): string {
    return (e.target as HTMLTextAreaElement).value;
  }

  private async cargar(): Promise<void> {
    this.cargando.set(true);
    try {
      this.semanas.set(await this.jornadaApi.semana(this.lunes()));
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.cargando.set(false);
    }
  }

  private async cargarAlertas(): Promise<void> {
    try {
      if (this.verTodasAlertas()) {
        const [todas, abiertas] = await Promise.all([this.panelApi.alertas(undefined), this.panelApi.alertas('ABIERTA')]);
        this.alertas.set(todas);
        this.abiertas.set(abiertas);
      } else {
        const abiertas = await this.panelApi.alertas('ABIERTA');
        this.alertas.set(abiertas);
        this.abiertas.set(abiertas);
      }
    } catch (e) {
      this.avisos.error(e);
    }
  }
}

/** Valores de alertas: horas (semanales/diarias) o días, según el tipo. */
function valorAlerta(v: number, tipo: Alerta['tipo']): string {
  if (tipo === 'DIAS_EXTRA_EXCEDIDOS') {
    return `${v} ${v === 1 ? 'día' : 'días'}`;
  }
  return duracion(Math.round(v * 60));
}

function aFila(s: Semana, dias: string[], hoy: string): Fila {
  const porFecha = new Map(s.dias.map((d) => [d.fecha, d]));
  const pct = Math.max(0, s.porcentajeTopeExtra);
  const ancho = Math.min(100, pct);
  return {
    id: s.empleadoId,
    nombre: s.nombre,
    numero: s.numeroEmpleado,
    celdas: dias.map((f) => celda(f, porFecha.get(f), hoy, s.limites)),
    extra: hm(s.minutosExtra),
    extraClase: pct >= 90 ? 'alto' : pct >= 80 ? 'aviso' : '',
    barraAncho: `${ancho}%`,
    barraClase: pct >= 90 ? 'alto' : pct >= 80 ? 'aviso' : 'ok',
    tope: `${s.porcentajeTopeExtra} % de ${Number(s.limites.extraMaxSemanal)} h`,
    pct,
    faltas: s.faltas,
  };
}

function celda(fecha: string, d: JornadaDia | undefined, hoy: string, l: LimitesLft): Celda {
  const esHoy = fecha === hoy;
  if (!d) {
    return fecha > hoy ? { fecha, valor: '', nota: '', clase: 'vacia', esHoy } : { fecha, valor: '—', nota: 'sin datos', clase: 'vacia', esHoy };
  }
  const extraDia = d.minutosExtra > Number(l.extraMaxHorasDia) * 60;
  switch (d.estado) {
    case 'DESCANSO':
      return { fecha, valor: '', nota: 'descanso', clase: 'descanso', esHoy };
    case 'FESTIVO':
      return { fecha, valor: '', nota: 'festivo', clase: 'descanso', esHoy };
    case 'INCIDENCIA':
      return { fecha, valor: abreviar(d.incidencia), nota: d.incidencia ?? 'incidencia', clase: 'info', esHoy };
    case 'FALTA':
      return { fecha, valor: '—', nota: 'falta', clase: 'error', esHoy };
    case 'SIN_SALIDA':
      return { fecha, valor: '—', nota: 'sin salida', clase: 'error', esHoy };
    case 'PENDIENTE':
      return { fecha, valor: '—', nota: 'sin llegar', clase: 'hoy', esHoy };
    case 'EN_CURSO': {
      const comiendo = !!d.comidaInicio && !d.comidaFin;
      return {
        fecha,
        valor: hm(d.minutosTrabajados),
        nota: comiendo ? `comiendo desde ${d.comidaInicio}`
          : d.minutosRetardo > 0 ? `en curso · +${duracion(d.minutosRetardo)}` : 'en curso',
        clase: d.minutosRetardo > 0 ? 'aviso' : 'hoy',
        esHoy,
      };
    }
    case 'DESCANSO_TRABAJADO':
    case 'FESTIVO_TRABAJADO':
      return { fecha, valor: hm(d.minutosTrabajados), nota: d.estado === 'FESTIVO_TRABAJADO' ? 'festivo trabajado' : 'descanso trabajado', clase: 'aviso', esHoy };
    case 'SIN_TURNO':
      return { fecha, valor: hm(d.minutosTrabajados), nota: 'sin turno', clase: 'vacia', esHoy };
    default: {
      const exceso = d.minutosComidaExceso ?? 0;
      const notaExtra = d.extraEstado === 'POR_APROBAR' ? `+${hm(d.minutosExtra)} por aprobar`
        : d.extraEstado === 'NO_AUTORIZADA' ? `+${hm(d.minutosExtra)} no autorizada`
        : d.extraEstado === 'PARCIAL' ? `+${hm(d.minutosExtraAprobados ?? 0)} de ${hm(d.minutosExtra)} extra`
        : `+${hm(d.minutosExtra)} extra`;
      const nota = d.minutosExtra > 0 ? notaExtra
        : d.minutosRetardo > 0 ? `+${duracion(d.minutosRetardo)} tarde`
        : exceso > 0 ? `comida +${duracion(exceso)}`
        : d.comidaNoChecada ? 'no checó comida'
        : '';
      const clase = extraDia ? 'error' : d.minutosExtra > 0 || d.minutosRetardo > 0 || exceso > 0 ? 'aviso' : 'ok';
      return { fecha, valor: hm(d.minutosTrabajados), nota, clase, esHoy, detalle: detalleComida(d) };
    }
  }
}

/** Para el globo de la celda: la comida del día. */
function detalleComida(d: JornadaDia): string | undefined {
  if (d.comidaInicio && d.comidaFin) {
    const exceso = d.minutosComidaExceso ?? 0;
    return `Comida ${d.comidaInicio}–${d.comidaFin} (${duracion(d.minutosComida)})` + (exceso > 0 ? ` · ${duracion(exceso)} de más` : '');
  }
  if (d.comidaNoChecada) {
    return `No checó comida: se descontaron ${duracion(d.minutosComida)}`;
  }
  return undefined;
}

/** "Vacaciones" → "Vacac.", "Incapacidad del IMSS" → "Incap." (cabe en la celda). */
function abreviar(texto: string | null): string {
  if (!texto) {
    return 'Inc.';
  }
  const palabra = texto.split(/\s+/)[0];
  return palabra.length <= 6 ? palabra : `${palabra.slice(0, 5)}.`;
}
