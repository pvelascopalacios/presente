import { Marca } from '../../../shared/marca/marca';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { ContadorApi } from '../nucleo/contador.api';
import { ContadorAuthService } from '../nucleo/contador-auth.service';
import { EmpresaCliente, TipoDescarga } from '../nucleo/contador.models';
import { AvisoService } from '../../../core/ui/aviso.service';
import { fechaIso, hoyIso, lunesDe, sumarDias } from '../../../core/ui/formato';
import { ConsolaIcono } from '../../consola/nucleo/consola-icono';

type TipoPeriodo = 'SEMANA' | 'QUINCENA' | 'MES' | 'OTRO';
type Filtro = 'TODAS' | 'PENDIENTES' | 'PAUSADAS';
type Tema = 'claro' | 'oscuro';

interface OpcionDescarga {
  tipo: TipoDescarga;
  titulo: string;
  texto: string;
}

const OPCIONES: OpcionDescarga[] = [
  { tipo: 'concentrado', titulo: 'Concentrado para nómina', texto: 'Días, faltas, retardos, horas y extra al doble y triple.' },
  { tipo: 'checadas', titulo: 'Checadas', texto: 'Todas las del periodo, con su estado y correcciones.' },
  { tipo: 'asistencia', titulo: 'Asistencia', texto: 'Resumen y detalle por día, con incidencias.' },
  { tipo: 'horas-extra', titulo: 'Horas extra por semana', texto: 'Doble, triple y fuera de ley contra los topes de la LFT.' },
];

const TIPOS_PERIODO: { id: TipoPeriodo; texto: string }[] = [
  { id: 'SEMANA', texto: 'Semana' },
  { id: 'QUINCENA', texto: 'Quincena' },
  { id: 'MES', texto: 'Mes' },
  { id: 'OTRO', texto: 'Otro' },
];

const FILTROS: { id: Filtro; texto: string }[] = [
  { id: 'TODAS', texto: 'Todas' },
  { id: 'PENDIENTES', texto: 'Con pendientes' },
  { id: 'PAUSADAS', texto: 'Pausadas' },
];

const HORA = new Intl.DateTimeFormat('es-MX', { hour: 'numeric', minute: '2-digit' });
const DIA_HORA = new Intl.DateTimeFormat('es-MX', { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit' });
const HOY_LARGO = new Intl.DateTimeFormat('es-MX', { weekday: 'long', day: 'numeric', month: 'long' });
const DIA_MES = new Intl.DateTimeFormat('es-MX', { day: 'numeric', month: 'short' });
const DIA_MES_ANIO = new Intl.DateTimeFormat('es-MX', { day: 'numeric', month: 'short', year: 'numeric' });
const LLAVE_TEMA = 'checador.contador.tema';

function deIso(iso: string): Date {
  const [a, m, d] = iso.split('-').map(Number);
  return new Date(a, m - 1, d);
}

function temaInicial(): Tema {
  try {
    const t = localStorage.getItem(LLAVE_TEMA);
    if (t === 'claro' || t === 'oscuro') {
      return t;
    }
  } catch {
    // sin almacenamiento
  }
  return typeof window !== 'undefined' && window.matchMedia?.('(prefers-color-scheme: dark)').matches ? 'oscuro' : 'claro';
}

/**
 * Rango del periodo elegido. desplazamiento 0 = el último periodo ya cerrado (lo normal al hacer nómina);
 * +1 = el que está en curso (termina hoy).
 */
function rango(tipo: Exclude<TipoPeriodo, 'OTRO'>, desplazamiento: number): { desde: string; hasta: string } {
  const hoy = new Date();
  if (tipo === 'SEMANA') {
    const lunes = sumarDias(lunesDe(hoyIso()), 7 * (desplazamiento - 1));
    return { desde: lunes, hasta: sumarDias(lunes, 6) };
  }
  if (tipo === 'MES') {
    const a = hoy.getFullYear();
    const m = hoy.getMonth() - 1 + desplazamiento;
    return { desde: fechaIso(new Date(a, m, 1)), hasta: fechaIso(new Date(a, m + 1, 0)) };
  }
  // Quincena: se cuentan como índice (mes * 2 + 0|1). La cerrada más reciente es la base.
  const actual = hoy.getMonth() * 2 + (hoy.getDate() > 15 ? 1 : 0);
  const idx = actual - 1 + desplazamiento;
  const mes = Math.floor(idx / 2);
  const segunda = ((idx % 2) + 2) % 2 === 1;
  const a = hoy.getFullYear();
  return segunda
    ? { desde: fechaIso(new Date(a, mes, 16)), hasta: fechaIso(new Date(a, mes + 1, 0)) }
    : { desde: fechaIso(new Date(a, mes, 1)), hasta: fechaIso(new Date(a, mes, 15)) };
}

/** "Mis clientes": las empresas del contador, entrar a una y preparar la nómina de varias a la vez. */
@Component({
  selector: 'app-contador-clientes',
  imports: [Marca, ConsolaIcono],
  templateUrl: './contador-clientes.html',
  styleUrl: './contador-clientes.scss',
  host: { '[attr.data-tema]': 'tema()', '(document:click)': 'menuAbierto.set(false)' },
})
export class ContadorClientes implements OnInit {
  protected readonly auth = inject(ContadorAuthService);
  private readonly api = inject(ContadorApi);
  protected readonly avisos = inject(AvisoService);

  protected readonly opciones = OPCIONES;
  protected readonly tiposPeriodo = TIPOS_PERIODO;
  protected readonly filtros = FILTROS;

  protected readonly empresas = signal<EmpresaCliente[]>(this.auth.empresas());
  protected readonly cargando = signal(true);
  protected readonly busqueda = signal('');
  protected readonly filtro = signal<Filtro>('TODAS');
  protected readonly entrandoId = signal<number | null>(null);
  protected readonly menuAbierto = signal(false);
  protected readonly tema = signal<Tema>(temaInicial());

  // ---- Nómina ----
  protected readonly tipoPeriodo = signal<TipoPeriodo>('QUINCENA');
  protected readonly desplazamiento = signal(0);
  protected readonly desdeOtro = signal(rango('QUINCENA', 0).desde);
  protected readonly hastaOtro = signal(rango('QUINCENA', 0).hasta);
  protected readonly tipos = signal<Set<TipoDescarga>>(new Set(['concentrado', 'checadas']));
  /** Empresas elegidas para la descarga; al cargar = todas las activas. */
  protected readonly elegidas = signal<Set<number>>(new Set());
  protected readonly empresasAbiertas = signal(false);
  protected readonly descargando = signal(false);

  protected readonly hoyTexto = HOY_LARGO.format(new Date());

  protected readonly primerNombre = computed(() => (this.auth.contador()?.nombre ?? '').trim().split(/\s+/)[0] ?? '');

  private readonly ordenadas = computed(() =>
    [...this.empresas()].sort((a, b) => {
      if (a.activo !== b.activo) {
        return a.activo ? -1 : 1;
      }
      const pa = a.porRevisar + a.rechazadas > 0 ? 0 : 1;
      const pb = b.porRevisar + b.rechazadas > 0 ? 0 : 1;
      return pa - pb || a.nombre.localeCompare(b.nombre, 'es');
    }),
  );

  protected readonly conteos = computed(() => {
    const l = this.empresas();
    return {
      TODAS: l.length,
      PENDIENTES: l.filter((e) => e.activo && e.porRevisar + e.rechazadas > 0).length,
      PAUSADAS: l.filter((e) => !e.activo).length,
    } as Record<Filtro, number>;
  });

  protected readonly visibles = computed(() => {
    const q = this.busqueda().trim().toLowerCase();
    const f = this.filtro();
    return this.ordenadas().filter(
      (e) =>
        (f === 'TODAS' || (f === 'PAUSADAS' ? !e.activo : e.activo && e.porRevisar + e.rechazadas > 0)) &&
        (!q || e.nombre.toLowerCase().includes(q) || e.clave.toLowerCase().includes(q)),
    );
  });

  protected readonly totales = computed(() => {
    const l = this.empresas();
    const ultima = l
      .map((e) => e.ultimaChecada)
      .filter((x): x is string => !!x)
      .sort()
      .pop();
    return {
      empresas: l.length,
      empleados: l.reduce((s, e) => s + e.empleados, 0),
      checadasHoy: l.reduce((s, e) => s + e.checadasHoy, 0),
      porRevisar: l.reduce((s, e) => s + e.porRevisar, 0),
      empresasPorRevisar: l.filter((e) => e.porRevisar > 0).length,
      rechazadas: l.reduce((s, e) => s + e.rechazadas, 0),
      ultimaHoy: ultima && new Date(ultima).toDateString() === new Date().toDateString() ? HORA.format(new Date(ultima)) : null,
    };
  });

  protected readonly periodo = computed(() => {
    const t = this.tipoPeriodo();
    if (t === 'OTRO') {
      return { desde: this.desdeOtro(), hasta: this.hastaOtro() };
    }
    const r = rango(t, this.desplazamiento());
    const hoy = hoyIso();
    return { desde: r.desde, hasta: r.hasta > hoy ? hoy : r.hasta };
  });

  protected readonly periodoTexto = computed(() => {
    const { desde, hasta } = this.periodo();
    const d = deIso(desde);
    const h = deIso(hasta);
    const mismoAnio = d.getFullYear() === h.getFullYear();
    const inicio = mismoAnio ? DIA_MES.format(d) : DIA_MES_ANIO.format(d);
    const dIni = d.getMonth() === h.getMonth() && mismoAnio ? String(d.getDate()) : inicio;
    const enCurso = this.tipoPeriodo() !== 'OTRO' && this.desplazamiento() > 0;
    return `${dIni} – ${DIA_MES_ANIO.format(h)}${enCurso ? ' · en curso' : ''}`;
  });

  /** No se avanza más allá del periodo en curso. */
  protected readonly puedeSiguiente = computed(() => {
    const t = this.tipoPeriodo();
    return t !== 'OTRO' && rango(t, this.desplazamiento() + 1).desde <= hoyIso();
  });

  protected readonly rangoInvalido = computed(() => this.periodo().hasta < this.periodo().desde);

  protected readonly activas = computed(() => this.ordenadas().filter((e) => e.activo));

  protected readonly conPendientesElegidas = computed(() =>
    this.activas().filter((e) => this.elegidas().has(e.empresaId) && e.porRevisar > 0),
  );

  protected readonly avisoPendientes = computed(() => {
    const l = this.conPendientesElegidas();
    if (l.length === 0) {
      return null;
    }
    if (l.length === 1) {
      const e = l[0];
      return `${e.nombre} tiene ${e.porRevisar} ${e.porRevisar === 1 ? 'checada' : 'checadas'} por revisar: su concentrado puede cambiar.`;
    }
    return `${l.length} empresas tienen checadas por revisar: sus concentrados pueden cambiar.`;
  });

  protected readonly resumenDescarga = computed(() => {
    const n = this.elegidas().size;
    const t = this.tipos().size;
    return `${n} ${n === 1 ? 'empresa' : 'empresas'} · ${t} ${t === 1 ? 'archivo' : 'archivos'} por empresa`;
  });

  ngOnInit(): void {
    void this.cargar();
  }

  protected async cargar(): Promise<void> {
    this.cargando.set(true);
    try {
      const lista = await this.api.empresas();
      this.empresas.set(lista);
      this.auth.recordarEmpresas(lista);
      if (this.elegidas().size === 0) {
        this.elegidas.set(new Set(lista.filter((e) => e.activo).map((e) => e.empresaId)));
      }
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.cargando.set(false);
    }
  }

  protected async entrar(e: EmpresaCliente): Promise<void> {
    if (!e.activo) {
      this.avisos.info('El panel de esta empresa está pausado. Avísale a tu cliente para que lo reactive.');
      return;
    }
    this.entrandoId.set(e.empresaId);
    try {
      await this.auth.entrarEmpresa(e.empresaId);
    } catch (err) {
      this.avisos.error(err);
    } finally {
      this.entrandoId.set(null);
    }
  }

  // ---- Menú y tema ----

  protected alternarMenu(ev: Event): void {
    ev.stopPropagation();
    this.menuAbierto.set(!this.menuAbierto());
  }

  protected alternarTema(): void {
    const t: Tema = this.tema() === 'oscuro' ? 'claro' : 'oscuro';
    this.tema.set(t);
    try {
      localStorage.setItem(LLAVE_TEMA, t);
    } catch {
      // dura lo que dure la pestaña
    }
  }

  // ---- Periodo ----

  protected elegirTipoPeriodo(t: TipoPeriodo): void {
    if (t === 'OTRO') {
      const actual = this.periodo();
      this.desdeOtro.set(actual.desde);
      this.hastaOtro.set(actual.hasta);
    }
    this.tipoPeriodo.set(t);
    this.desplazamiento.set(0);
  }

  protected moverPeriodo(paso: number): void {
    if (paso > 0 && !this.puedeSiguiente()) {
      return;
    }
    this.desplazamiento.set(this.desplazamiento() + paso);
  }

  // ---- Archivos y empresas ----

  protected alternarTipo(t: TipoDescarga): void {
    const n = new Set(this.tipos());
    if (n.has(t)) {
      n.delete(t);
    } else {
      n.add(t);
    }
    this.tipos.set(n);
  }

  protected alternarEmpresa(id: number): void {
    const n = new Set(this.elegidas());
    if (n.has(id)) {
      n.delete(id);
    } else {
      n.add(id);
    }
    this.elegidas.set(n);
  }

  protected elegirTodas(todas: boolean): void {
    this.elegidas.set(todas ? new Set(this.activas().map((e) => e.empresaId)) : new Set());
  }

  protected async descargar(): Promise<void> {
    if (this.rangoInvalido()) {
      this.avisos.info('La fecha final no puede ser anterior a la inicial.');
      return;
    }
    if (this.tipos().size === 0 || this.elegidas().size === 0) {
      this.avisos.info('Elige al menos un archivo y una empresa.');
      return;
    }
    const { desde, hasta } = this.periodo();
    this.descargando.set(true);
    try {
      await this.api.descargar(desde, hasta, [...this.tipos()], [...this.elegidas()]);
      this.avisos.ok('Descarga lista.');
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.descargando.set(false);
    }
  }

  // ---- Apoyo ----

  protected ultima(e: EmpresaCliente): string {
    if (!e.ultimaChecada) {
      return 'sin checadas';
    }
    const d = new Date(e.ultimaChecada);
    return d.toDateString() === new Date().toDateString() ? `hoy ${HORA.format(d)}` : DIA_HORA.format(d);
  }

  protected iniciales(nombre: string): string {
    return (
      nombre
        .split(/\s+/)
        .filter((p) => p.length > 2)
        .slice(0, 2)
        .map((p) => p[0].toUpperCase())
        .join('') || nombre.slice(0, 2).toUpperCase()
    );
  }

  protected tono(e: EmpresaCliente): string {
    return e.activo ? `t${e.empresaId % 5}` : 't5';
  }

  protected leerValor(e: Event): string {
    return (e.target as HTMLInputElement).value;
  }
}
