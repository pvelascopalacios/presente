import { Component, computed, effect, ElementRef, inject, OnInit, signal, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { AnaliticaApi } from '../../core/data/analitica.api';
import { ConfigApi } from '../../core/data/config.api';
import { FiscalApi } from '../../core/data/fiscal.api';
import { Analitica, FiltroAnalitica, GrupoAnalitica, MesAnalitica, PeriodoAnalitica } from '../../core/models/analitica.models';
import { Area } from '../../core/models/empleado.models';
import { RazonSocial } from '../../core/models/fiscal.models';
import { Sucursal } from '../../core/models/panel.models';
import { AvisoService } from '../../core/ui/aviso.service';
import { ConsolaIcono } from '../consola/nucleo/consola-icono';

const MESES = ['Ene', 'Feb', 'Mar', 'Abr', 'May', 'Jun', 'Jul', 'Ago', 'Sep', 'Oct', 'Nov', 'Dic'];
const MESES_LARGOS = ['enero', 'febrero', 'marzo', 'abril', 'mayo', 'junio', 'julio', 'agosto', 'septiembre', 'octubre',
  'noviembre', 'diciembre'];
const DIAS = ['Lun', 'Mar', 'Mié', 'Jue', 'Vie', 'Sáb', 'Dom'];

/** Alto de las gráficas en píxeles. El ancho se mide de la tarjeta, así el texto no se estira. */
const ALTO = 220;
const IZQ = 40;
const ABAJO = 24;
const ARRIBA = 12;

interface Delta {
  texto: string;
  tono: 'bien' | 'mal' | 'neutro';
}

interface Punto {
  x: number;
  y: number;
  valor: number;
  etiqueta: string;
}

interface Barra {
  x: number;
  y: number;
  ancho: number;
  alto: number;
  valor: string;
  etiqueta: string;
}

interface Fila {
  dia: string;
  celdas: { retardos: number; nivel: number }[];
}

@Component({
  selector: 'app-analitica',
  imports: [RouterLink, ConsolaIcono],
  templateUrl: './analitica.html',
  styleUrl: './analitica.scss',
})
export class AnaliticaPagina implements OnInit {
  private readonly api = inject(AnaliticaApi);
  private readonly config = inject(ConfigApi);
  private readonly fiscalApi = inject(FiscalApi);
  private readonly avisos = inject(AvisoService);
  protected readonly auth = inject(AuthService);

  /** Ancho real en píxeles de la tarjeta de la gráfica (se mide con ResizeObserver). */
  protected readonly ancho = signal(460);
  private readonly lienzo = viewChild<ElementRef<HTMLElement>>('lienzo');
  protected readonly alto = ALTO;
  protected readonly izq = IZQ;
  protected readonly base = ALTO - ABAJO;

  protected readonly periodos: { id: PeriodoAnalitica; texto: string }[] = [
    { id: 'ULTIMOS_6', texto: 'Últimos 6 meses' },
    { id: 'ULTIMOS_12', texto: 'Últimos 12 meses' },
    { id: 'ANIO', texto: 'Este año' },
  ];

  protected readonly filtro = signal<FiltroAnalitica>({
    periodo: 'ULTIMOS_6', agrupar: 'SUCURSAL', sucursalId: 0, areaId: 0, razonSocialId: 0,
  });
  protected readonly datos = signal<Analitica | null>(null);
  protected readonly cargando = signal(true);
  protected readonly sucursales = signal<Sucursal[]>([]);
  protected readonly areas = signal<Area[]>([]);
  protected readonly razones = signal<RazonSocial[]>([]);

  protected readonly verFichas = computed(() => this.auth.puede('EMPLEADOS_VER'));

  // ---------------------------------------------------------------- resumen

  protected readonly actual = computed(() => this.datos()?.resumen.actual ?? null);
  protected readonly anterior = computed(() => this.datos()?.resumen.anterior ?? null);
  protected readonly mesActual = computed(() => {
    const a = this.actual();
    return a ? MESES[Number(a.mes.slice(5)) - 1].toLowerCase() : '';
  });
  protected readonly mesAnterior = computed(() => {
    const a = this.anterior();
    return a ? MESES[Number(a.mes.slice(5)) - 1].toLowerCase() : '';
  });

  protected readonly deltaPuntualidad = computed<Delta | null>(() => {
    const a = this.actual()?.puntualidad;
    const b = this.anterior()?.puntualidad;
    if (a == null || b == null) {
      return null;
    }
    const d = Math.round((a - b) * 10) / 10;
    if (d === 0) {
      return { texto: `Igual que ${this.mesAnterior()}`, tono: 'neutro' };
    }
    return { texto: `${d > 0 ? '+' : '−'}${Math.abs(d).toFixed(1)} pts vs ${this.mesAnterior()}`, tono: d > 0 ? 'bien' : 'mal' };
  });

  protected readonly deltaRetardos = computed(() => this.deltaConteo(this.actual()?.retardos, this.anterior()?.retardos));
  protected readonly deltaFaltas = computed(() => this.deltaConteo(this.actual()?.faltas, this.anterior()?.faltas));

  protected readonly sinDatos = computed(() => {
    const d = this.datos();
    return !!d && d.meses.every((m) => m.diasConEntrada === 0 && m.faltas === 0 && m.minutosExtra === 0);
  });

  protected readonly rango = computed(() => {
    const d = this.datos();
    return d ? `${this.mesLargo(d.desde.slice(0, 7))} a ${this.mesLargo(d.hasta.slice(0, 7))}` : '';
  });

  // ---------------------------------------------------------------- gráficas

  private readonly etiquetas = computed(() => {
    const meses = this.datos()?.meses ?? [];
    const varios = new Set(meses.map((m) => m.mes.slice(0, 4))).size > 1;
    return meses.map((m) => MESES[Number(m.mes.slice(5)) - 1] + (varios ? ' ' + m.mes.slice(2, 4) : ''));
  });

  private readonly paso = computed(() => {
    const n = this.datos()?.meses.length ?? 1;
    return (this.ancho() - IZQ - 12) / Math.max(1, n);
  });

  protected readonly ejeX = computed(() =>
    this.etiquetas().map((texto, i) => ({ texto, x: IZQ + this.paso() * (i + 0.5) })),
  );

  /** Máximo "bonito" del eje Y y sus marcas. */
  private escala(max: number): number[] {
    if (max <= 0) {
      return [0, 1];
    }
    const crudo = Math.max(1, max / 4);
    const p = Math.pow(10, Math.floor(Math.log10(crudo)));
    const paso = [1, 2, 5, 10].map((m) => m * p).find((x) => x >= crudo) ?? crudo;
    const marcas: number[] = [];
    for (let v = 0; v <= max + paso * 0.001; v += paso) {
      marcas.push(Math.round(v));
    }
    if (marcas[marcas.length - 1] < max) {
      marcas.push(Math.round(marcas[marcas.length - 1] + paso));
    }
    return marcas;
  }

  private y(valor: number, tope: number): number {
    return this.base - (valor / tope) * (this.base - ARRIBA);
  }

  protected readonly marcasLineas = computed(() => {
    const meses = this.datos()?.meses ?? [];
    const marcas = this.escala(Math.max(0, ...meses.map((m) => Math.max(m.retardos, m.faltas))));
    const tope = marcas[marcas.length - 1];
    return marcas.map((v) => ({ v, y: this.y(v, tope) }));
  });

  private puntos(valor: (m: MesAnalitica) => number): Punto[] {
    const meses = this.datos()?.meses ?? [];
    const marcas = this.marcasLineas();
    const tope = marcas[marcas.length - 1].v;
    const et = this.etiquetas();
    return meses.map((m, i) => ({
      x: IZQ + this.paso() * (i + 0.5), y: this.y(valor(m), tope), valor: valor(m), etiqueta: et[i],
    }));
  }

  protected readonly puntosRetardos = computed(() => this.puntos((m) => m.retardos));
  protected readonly puntosFaltas = computed(() => this.puntos((m) => m.faltas));
  protected readonly lineaRetardos = computed(() => this.linea(this.puntosRetardos()));
  protected readonly lineaFaltas = computed(() => this.linea(this.puntosFaltas()));

  private linea(p: Punto[]): string {
    return p.map((q, i) => `${i ? 'L' : 'M'}${q.x.toFixed(1)} ${q.y.toFixed(1)}`).join(' ');
  }

  protected readonly marcasExtra = computed(() => {
    const meses = this.datos()?.meses ?? [];
    const marcas = this.escala(Math.max(0, ...meses.map((m) => m.minutosExtra / 60)));
    const tope = marcas[marcas.length - 1];
    return marcas.map((v) => ({ v, y: this.y(v, tope) }));
  });

  protected readonly barras = computed<Barra[]>(() => {
    const meses = this.datos()?.meses ?? [];
    const marcas = this.marcasExtra();
    const tope = marcas[marcas.length - 1].v;
    const ancho = Math.min(28, this.paso() * 0.55);
    const et = this.etiquetas();
    return meses.map((m, i) => {
      const h = m.minutosExtra / 60;
      const y = this.y(h, tope);
      return {
        x: IZQ + this.paso() * (i + 0.5) - ancho / 2, y, ancho, alto: this.base - y,
        valor: this.horas(m.minutosExtra), etiqueta: et[i],
      };
    });
  });

  // ---------------------------------------------------------------- comparativo

  protected readonly promedio = computed(() => this.actual()?.puntualidad ?? null);

  protected bajo(g: GrupoAnalitica): boolean {
    const p = this.promedio();
    return p != null && g.puntualidad != null && g.puntualidad < p - 3;
  }

  protected readonly tituloGrupo = computed(() => (this.filtro().agrupar === 'SUCURSAL' ? 'Sucursal' : 'Área'));

  // ---------------------------------------------------------------- mapa

  protected readonly horasMapa = computed(() =>
    [...new Set((this.datos()?.mapa ?? []).map((c) => c.hora))].sort((a, b) => a - b),
  );

  protected readonly filasMapa = computed<Fila[]>(() => {
    const mapa = this.datos()?.mapa ?? [];
    const horas = this.horasMapa();
    const max = Math.max(1, ...mapa.map((c) => c.retardos));
    const dias = mapa.some((c) => c.dia === 7) ? 7 : 6;
    const filas: Fila[] = [];
    for (let d = 1; d <= dias; d++) {
      filas.push({
        dia: DIAS[d - 1],
        celdas: horas.map((h) => {
          const r = mapa.find((c) => c.dia === d && c.hora === h)?.retardos ?? 0;
          return { retardos: r, nivel: r === 0 ? 0 : Math.max(1, Math.ceil((r / max) * 4)) };
        }),
      });
    }
    return filas;
  });

  protected readonly columnasMapa = computed(() => `44px repeat(${this.horasMapa().length}, minmax(0, 1fr))`);

  // ---------------------------------------------------------------- filtros

  protected readonly sucursalElegida = computed(
    () => this.sucursales().find((s) => s.sucursalId === this.filtro().sucursalId)?.nombre ?? null,
  );
  protected readonly areaElegida = computed(() => this.areas().find((a) => a.areaId === this.filtro().areaId)?.nombre ?? null);

  constructor() {
    // El SVG usa el ancho real de la tarjeta: así las letras de los ejes no crecen en pantallas anchas.
    effect((alLimpiar) => {
      const el = this.lienzo()?.nativeElement;
      if (!el || typeof ResizeObserver === 'undefined') {
        return;
      }
      const obs = new ResizeObserver(() => {
        const w = Math.round(el.clientWidth);
        if (w > 0) {
          this.ancho.set(w);
        }
      });
      obs.observe(el);
      alLimpiar(() => obs.disconnect());
    });
  }

  protected readonly sinExtra = computed(() => (this.datos()?.meses ?? []).every((m) => m.minutosExtra === 0));

  ngOnInit(): void {
    void this.config.sucursales().then((l) => this.sucursales.set(l.filter((s) => s.activo))).catch(() => undefined);
    void this.config.areas().then((l) => this.areas.set(l.filter((a) => a.activo))).catch(() => undefined);
    void this.fiscalApi.listar().then((l) => this.razones.set(l.filter((r) => r.activo))).catch(() => undefined);
    void this.cargar();
  }

  protected cambiar(campo: 'periodo' | 'sucursalId' | 'areaId' | 'razonSocialId', e: Event): void {
    const v = (e.target as HTMLSelectElement).value;
    this.filtro.update((f) => ({ ...f, [campo]: campo === 'periodo' ? v : Number(v) }));
    void this.cargar();
  }

  protected agrupar(a: 'SUCURSAL' | 'AREA'): void {
    if (this.filtro().agrupar !== a) {
      this.filtro.update((f) => ({ ...f, agrupar: a }));
      void this.cargar();
    }
  }

  /** Tocar una sucursal la filtra y abre sus áreas; tocar un área la filtra. */
  protected abrir(g: GrupoAnalitica): void {
    if (g.id == null) {
      return;
    }
    if (this.filtro().agrupar === 'SUCURSAL') {
      this.filtro.update((f) => ({ ...f, sucursalId: g.id ?? 0, agrupar: 'AREA' }));
    } else {
      this.filtro.update((f) => ({ ...f, areaId: g.id ?? 0 }));
    }
    void this.cargar();
  }

  protected quitar(campo: 'sucursalId' | 'areaId'): void {
    this.filtro.update((f) => ({ ...f, [campo]: 0 }));
    void this.cargar();
  }

  private async cargar(): Promise<void> {
    this.cargando.set(true);
    try {
      this.datos.set(await this.api.ver(this.filtro()));
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.cargando.set(false);
    }
  }

  // ---------------------------------------------------------------- exportar

  protected exportar(): void {
    const d = this.datos();
    if (!d) {
      return;
    }
    const filas: (string | number)[][] = [
      ['Mes', 'Personas', 'Puntualidad %', 'Retardos', 'Faltas', 'Horas extra', 'Personas con extra'],
      ...d.meses.map((m) => [this.mesLargo(m.mes), m.personas, m.puntualidad ?? '', m.retardos, m.faltas,
        this.horasDecimal(m.minutosExtra), m.personasConExtra]),
      [],
      [`${this.tituloGrupo()} (${this.mesLargo(d.resumen.actual.mes)})`, 'Personas', 'Puntualidad %', 'Retardos', 'Faltas', 'Horas extra'],
      ...d.grupos.map((g) => [g.nombre, g.personas, g.puntualidad ?? '', g.retardos, g.faltas, this.horasDecimal(g.minutosExtra)]),
      [],
      [`Personas a revisar (${this.mesLargo(d.resumen.actual.mes)})`, 'Número', 'Sucursal', 'Retardos', 'Faltas', 'Minutos de retardo'],
      ...d.personas.map((p) => [p.nombre, p.numero, p.sucursal ?? '', p.retardos, p.faltas, p.minutosRetardo]),
    ];
    const csv = '﻿' + filas.map((f) => f.map((c) => celda(c)).join(',')).join('\r\n') + '\r\n';
    const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
    const a = document.createElement('a');
    a.href = url;
    a.download = `analitica_${d.desde.slice(0, 7)}_${d.hasta.slice(0, 7)}.csv`;
    a.click();
    URL.revokeObjectURL(url);
  }

  // ---------------------------------------------------------------- formato

  protected horas(minutos: number): string {
    const h = minutos / 60;
    return (h >= 100 ? Math.round(h) : Math.round(h * 10) / 10).toLocaleString('es-MX') + ' h';
  }

  private horasDecimal(minutos: number): string {
    return (Math.round((minutos / 60) * 100) / 100).toFixed(2);
  }

  protected pct(v: number | null): string {
    return v == null ? '—' : v.toFixed(1) + '%';
  }

  protected mesLargo(mes: string): string {
    return MESES_LARGOS[Number(mes.slice(5)) - 1] + ' ' + mes.slice(0, 4);
  }

  private deltaConteo(a: number | undefined, b: number | undefined): Delta | null {
    if (a == null || b == null) {
      return null;
    }
    const d = a - b;
    if (d === 0) {
      return { texto: `Igual que ${this.mesAnterior()}`, tono: 'neutro' };
    }
    return { texto: `${Math.abs(d)} ${d < 0 ? 'menos' : 'más'} que ${this.mesAnterior()}`, tono: d < 0 ? 'bien' : 'mal' };
  }
}

function celda(v: string | number): string {
  let s = String(v);
  if (/^[=+\-@]/.test(s) && !/^-?\d+(\.\d+)?$/.test(s)) {
    s = "'" + s;
  }
  return /[",\r\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s;
}

