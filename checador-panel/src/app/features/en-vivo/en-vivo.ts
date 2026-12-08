import { Component, computed, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { PanelApi } from '../../core/data/panel.api';
import { PendientesService } from '../../core/data/pendientes.service';
import { PASOS_INICIALES, PrimerosPasos, PrimerosPasosApi } from '../../core/data/primeros-pasos.api';
import { Alerta, Dispositivo, EnVivo, EnVivoEmpleado, EstadoEnVivo, Sucursal } from '../../core/models/panel.models';
import { AvisoService } from '../../core/ui/aviso.service';
import { claseAlerta, cuandoAlerta, TITULO_ALERTA } from '../../core/ui/etiquetas';
import { duracion, hm, iniciales } from '../../core/ui/formato';
import { ConsolaIcono } from '../consola/nucleo/consola-icono';

const ACTUALIZAR_CADA_MS = 60_000;

type Filtro = 'TODOS' | 'SIN_LLEGAR' | 'DENTRO' | 'RETARDO' | 'INCIDENCIA';

const ESTADOS: Record<EstadoEnVivo, { texto: string; clase: string }> = {
  DENTRO: { texto: 'Dentro', clase: 'ok' },
  COMIENDO: { texto: 'Comiendo', clase: 'info' },
  SALIO: { texto: 'Salió', clase: 'lila' },
  POR_LLEGAR: { texto: 'Por llegar', clase: 'neutro' },
  SIN_LLEGAR: { texto: 'Sin llegar', clase: 'error' },
  INCIDENCIA: { texto: 'Incidencia', clase: 'info' },
  DESCANSO: { texto: 'Descanso', clase: 'neutro' },
  FESTIVO: { texto: 'Festivo', clase: 'neutro' },
  SIN_TURNO: { texto: 'Sin turno', clase: 'aviso' },
};

interface FilaVista {
  id: number;
  estado: EstadoEnVivo;
  iniciales: string;
  nombre: string;
  numero: string;
  estadoTexto: string;
  estadoClase: string;
  turno: string;
  entrada: string;
  salida: string;
  retardo: string;
  conRetardo: boolean;
  hoy: string;
  extra: string;
  barraAncho: string;
  barraClase: string;
  busqueda: string;
}

interface Atencion {
  clave: string;
  nivel: 'error' | 'aviso' | 'neutro';
  titulo: string;
  detalle: string;
  ruta: string;
  /** Bandeja de Checadas que abre (?bandeja=…). */
  bandeja?: string;
}

const MINUTOS = new Intl.DateTimeFormat('es-MX', { weekday: 'long', day: 'numeric', month: 'long' });

function normalizar(s: string): string {
  return s.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().trim();
}

/** "hace 3 min", "hace 2 h", "hace 4 días". */
function hace(iso: string | null): string {
  if (!iso) {
    return 'nunca se ha conectado';
  }
  const min = Math.round((Date.now() - new Date(iso).getTime()) / 60000);
  if (min < 1) {
    return 'hace un momento';
  }
  if (min < 60) {
    return `hace ${min} min`;
  }
  const h = Math.round(min / 60);
  if (h < 48) {
    return `hace ${h} h`;
  }
  return `hace ${Math.round(h / 24)} días`;
}

@Component({
  selector: 'app-en-vivo',
  imports: [RouterLink, ConsolaIcono],
  templateUrl: './en-vivo.html',
  styleUrl: './en-vivo.scss',
})
export class EnVivoPagina implements OnInit {
  private readonly api = inject(PanelApi);
  private readonly avisos = inject(AvisoService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly router = inject(Router);
  protected readonly auth = inject(AuthService);
  protected readonly pendientes = inject(PendientesService);
  private readonly guia = inject(PrimerosPasosApi);

  /** Guía de primeros pasos: barra arriba mientras falte algo para empezar a checar. */
  protected readonly guiaEstado = signal<PrimerosPasos | null>(null);
  protected readonly guiaOculta = signal(false);
  protected readonly guiaPendiente = computed(() => {
    const g = this.guiaEstado();
    return g !== null && g.completos < g.total;
  });
  protected readonly guiaSiguiente = computed(() => {
    const g = this.guiaEstado();
    const falta = PASOS_INICIALES.find((p) => !g?.pasos.find((x) => x.clave === p.clave)?.completo);
    return falta ?? null;
  });
  protected readonly guiaPct = computed(() => {
    const g = this.guiaEstado();
    return g ? Math.round((g.completos / g.total) * 100) : 0;
  });

  protected readonly datos = signal<EnVivo | null>(null);
  protected readonly cargando = signal(true);
  protected readonly sucursales = signal<Sucursal[]>([]);
  protected readonly sucursalId = signal<number | null>(null);
  protected readonly alertas = signal<Alerta[]>([]);
  protected readonly tablets = signal<Dispositivo[]>([]);
  protected readonly filtro = signal<Filtro>('TODOS');
  protected readonly busqueda = signal('');

  protected readonly fechaTexto = computed(() => {
    const d = this.datos();
    if (!d) {
      return 'Cargando…';
    }
    const [a, m, dia] = d.fecha.split('-').map(Number);
    const texto = MINUTOS.format(new Date(a, m - 1, dia));
    return `${texto.charAt(0).toUpperCase()}${texto.slice(1)} · ${d.hora}`;
  });

  // ---- Cómo va el día ----

  protected readonly resumen = computed(() => {
    const d = this.datos();
    if (!d) {
      return null;
    }
    const llegaron = d.dentro + d.salieron;
    const esperados = llegaron + d.sinLlegar + d.porLlegar;
    const minRetardo = d.empleados.reduce((s, e) => s + e.minutosRetardo, 0);
    const segmentos = [
      { clave: 'dentro', texto: 'Dentro', n: d.dentro, color: 'ok' },
      { clave: 'salio', texto: 'Ya salió', n: d.salieron, color: 'lila' },
      { clave: 'sin', texto: 'Sin llegar', n: d.sinLlegar, color: 'error' },
      { clave: 'por', texto: 'Por llegar', n: d.porLlegar, color: 'neutro' },
      { clave: 'inc', texto: 'Incidencia', n: d.conIncidencia, color: 'info' },
    ];
    return {
      llegaron,
      esperados,
      retardos: d.retardos,
      minRetardo: duracion(minRetardo),
      segmentos,
      hayBarra: segmentos.some((s) => s.n > 0),
    };
  });

  // ---- ¿Quién está? ----

  private readonly todas = computed<FilaVista[]>(() => (this.datos()?.empleados ?? []).map(aFila));

  protected readonly filtros = computed(() => {
    const f = this.todas();
    return [
      { id: 'TODOS' as Filtro, texto: 'Todos', n: f.length, clase: '' },
      { id: 'SIN_LLEGAR' as Filtro, texto: 'Sin llegar', n: f.filter((x) => x.estado === 'SIN_LLEGAR').length, clase: 'error' },
      { id: 'DENTRO' as Filtro, texto: 'Dentro', n: f.filter((x) => x.estado === 'DENTRO' || x.estado === 'COMIENDO').length, clase: '' },
      { id: 'RETARDO' as Filtro, texto: 'Con retardo', n: f.filter((x) => x.conRetardo).length, clase: 'aviso' },
      { id: 'INCIDENCIA' as Filtro, texto: 'Incidencia', n: f.filter((x) => x.estado === 'INCIDENCIA').length, clase: '' },
    ];
  });

  protected readonly filas = computed(() => {
    const f = this.filtro();
    const q = normalizar(this.busqueda());
    return this.todas().filter(
      (x) =>
        (f === 'TODOS' ||
          (f === 'RETARDO' ? x.conRetardo : f === 'DENTRO' ? x.estado === 'DENTRO' || x.estado === 'COMIENDO' : x.estado === f)) &&
        (!q || x.busqueda.includes(q)),
    );
  });

  // ---- Requiere atención ----

  protected readonly atencion = computed<Atencion[]>(() => {
    const p = this.pendientes.valores();
    const rh = this.auth.esRh();
    const alertas: Atencion[] = this.alertas().map((a) => ({
      clave: `a${a.alertaId}`,
      nivel: claseAlerta(a.tipo),
      titulo: TITULO_ALERTA[a.tipo],
      detalle: `${a.nombre} · ${a.detalle} · ${cuandoAlerta(a.fechaReferencia, a.semanal)}`,
      ruta: '/jornadas',
      bandeja: 'alertas',
    }));
    const plural = (n: number, uno: string, varios: string) => `${n} ${n === 1 ? uno : varios}`;
    const pend: (Atencion & { n: number; ver: boolean })[] = [
      { clave: 'rev', bandeja: 'revisar', n: p.checadasPorRevisar, ver: rh, nivel: 'aviso', titulo: plural(p.checadasPorRevisar, 'checada por revisar', 'checadas por revisar'), detalle: 'Rostro dudoso o PIN', ruta: '/checadas' },
      { clave: 'rech', bandeja: 'no-registradas', n: p.checadasRechazadas, ver: rh, nivel: 'aviso', titulo: plural(p.checadasRechazadas, 'checada sin conexión rechazada', 'checadas sin conexión rechazadas'), detalle: 'Llegaron de una tablet sin internet', ruta: '/checadas' },
      { clave: 'corr', bandeja: 'correcciones', n: p.correccionesPorAprobar, ver: rh, nivel: 'aviso', titulo: plural(p.correccionesPorAprobar, 'corrección por aprobar', 'correcciones por aprobar'), detalle: 'Solicitadas por jefes de área', ruta: '/checadas' },
      { clave: 'des', bandeja: 'desacuerdos', n: p.desacuerdos, ver: rh, nivel: 'aviso', titulo: plural(p.desacuerdos, 'desacuerdo del trabajador', 'desacuerdos del trabajador'), detalle: 'No estuvo de acuerdo con una corrección', ruta: '/checadas' },
      { clave: 'inc', n: p.incidenciasPorAprobar, ver: true, nivel: 'aviso', titulo: plural(p.incidenciasPorAprobar, 'incidencia por aprobar', 'incidencias por aprobar'), detalle: 'Vacaciones, permisos e incapacidades', ruta: '/incidencias' },
      { clave: 'acu', n: p.sinAcuerdo, ver: rh, nivel: 'neutro', titulo: plural(p.sinAcuerdo, 'empleado sin acuerdo de registro firmado', 'empleados sin acuerdo de registro firmado'), detalle: 'Se firma en la tablet al checar', ruta: '/empleados' },
    ];
    const orden = { error: 0, aviso: 1, neutro: 2 };
    return [...alertas, ...pend.filter((x) => x.ver && x.n > 0)].sort((a, b) => orden[a.nivel] - orden[b.nivel]);
  });

  // ---- Equipos ----

  protected readonly equipos = computed(() =>
    this.tablets()
      .filter((t) => t.activo && t.vinculado)
      .sort((a, b) => Number(a.enLinea) - Number(b.enLinea) || a.codigo.localeCompare(b.codigo)),
  );
  protected readonly enLinea = computed(() => this.equipos().filter((t) => t.enLinea).length);

  ngOnInit(): void {
    void this.cargarGuia();
    void this.cargarCatalogos();
    void this.cargar();
    const intervalo = setInterval(() => void this.cargar(true), ACTUALIZAR_CADA_MS);
    this.destroyRef.onDestroy(() => clearInterval(intervalo));
  }

  private async cargarGuia(): Promise<void> {
    if (!this.auth.esRh()) {
      return;
    }
    const empresaId = this.auth.usuario()?.empresaId;
    try {
      const g = await this.guia.estado();
      this.guiaEstado.set(g);
      this.guiaOculta.set(this.guia.barraOculta(empresaId));
      // Empresa recién creada: la primera vez se abre la bienvenida de la guía.
      if (g.completos <= 2 && g.completos < g.total && !this.guia.bienvenidaVista(empresaId)) {
        void this.router.navigate(['/primeros-pasos']);
      }
    } catch {
      // la guía es una ayuda: si falla, el panel sigue igual
    }
  }

  protected ocultarGuia(oculta: boolean): void {
    this.guiaOculta.set(oculta);
    this.guia.ocultarBarra(this.auth.usuario()?.empresaId, oculta);
  }

  protected cambiarSucursal(valor: string): void {
    this.sucursalId.set(valor ? Number(valor) : null);
    void this.cargar();
  }

  protected async cargar(silencioso = false): Promise<void> {
    if (!silencioso) {
      this.cargando.set(true);
    }
    try {
      const [datos, alertas] = await Promise.all([this.api.enVivo(this.sucursalId()), this.api.alertas('ABIERTA')]);
      this.datos.set(datos);
      this.alertas.set(alertas);
      if (this.auth.puede('TABLETS_ADMIN')) {
        this.tablets.set(await this.api.dispositivos());
      }
      if (!silencioso) {
        void this.pendientes.refrescar();
      }
    } catch (e) {
      if (!silencioso) {
        this.avisos.error(e);
      }
    } finally {
      this.cargando.set(false);
    }
  }

  private async cargarCatalogos(): Promise<void> {
    try {
      this.sucursales.set((await this.api.sucursales()).filter((s) => s.activo));
    } catch {
      // Sin catálogo se muestra solo "Todas".
    }
  }

  /** Puede abrir la ficha de las personas que ve. */
  protected readonly veFichas = computed(() => this.auth.puede('EMPLEADOS_VER'));

  protected abrirFicha(f: FilaVista): void {
    if (this.veFichas()) {
      void this.router.navigate(['/empleados', f.id]);
    }
  }

  protected leerValor(e: Event): string {
    return (e.target as HTMLInputElement).value;
  }

  protected equipoDetalle(t: Dispositivo): string {
    const partes = [hace(t.ultimaConexion)];
    if (t.bateria != null) {
      partes.push(`batería ${t.bateria} %`);
    }
    const cola = t.pendientesCola ?? 0;
    partes.push(cola === 0 ? 'nada por enviar' : `${cola} ${cola === 1 ? 'checada' : 'checadas'} por enviar`);
    return partes.join(' · ');
  }
}

function aFila(e: EnVivoEmpleado): FilaVista {
  const estado = ESTADOS[e.estado];
  const pct = Math.min(100, Math.max(0, e.porcentajeTopeExtra));
  const sinJornada = e.estado === 'INCIDENCIA' || e.estado === 'DESCANSO' || e.estado === 'FESTIVO';
  return {
    id: e.empleadoId,
    estado: e.estado,
    iniciales: iniciales(e.nombre),
    nombre: e.nombre,
    numero: e.numeroEmpleado,
    estadoTexto: e.estado === 'INCIDENCIA' && e.incidencia ? e.incidencia : estado.texto,
    estadoClase: estado.clase,
    turno: e.horaTurno ?? '—',
    entrada: e.entrada ?? '—',
    salida: e.salida ?? '',
    retardo: e.minutosRetardo > 0 ? `+${duracion(e.minutosRetardo)}` : '',
    conRetardo: e.minutosRetardo > 0,
    hoy: sinJornada ? '—' : hm(e.minutosHoy),
    extra: `${hm(e.minutosExtraSemana)} / ${Number(e.extraMaxSemanal)} h`,
    barraAncho: `${pct}%`,
    barraClase: pct >= 90 ? 'alto' : pct >= 80 ? 'aviso' : 'ok',
    busqueda: normalizar(`${e.nombre} ${e.numeroEmpleado}`),
  };
}
