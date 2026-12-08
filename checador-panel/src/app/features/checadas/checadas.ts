import { Component, computed, ElementRef, HostListener, inject, OnInit, signal, viewChild } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { mensajeDe } from '../../core/api/api-http.service';
import { UiApiError } from '../../core/api/api.models';
import { AuthService } from '../../core/auth/auth.service';
import { PanelApi } from '../../core/data/panel.api';
import { PendientesService } from '../../core/data/pendientes.service';
import { Checada, ChecadaRechazada, Correccion, EmpleadoResumen, UbicacionChecada, UmbralesRostro } from '../../core/models/panel.models';
import { AvisoService } from '../../core/ui/aviso.service';
import { fechaLarga, hoyIso, sumarDias } from '../../core/ui/formato';
import { gravedadUbicacion, metrosTexto, UbicacionChecadaVista } from '../../shared/ubicacion-checada/ubicacion-checada';
import { ConsolaIcono } from '../consola/nucleo/consola-icono';
import { CorreccionDialogo } from './correccion-dialogo/correccion-dialogo';
import { CorregirHora } from './corregir-hora/corregir-hora';
import { Aclaracion, PortalRhApi } from '../../core/data/portal-rh.api';
import { PrivacidadApi } from '../../core/data/privacidad.api';
import { Desacuerdo } from '../../core/models/privacidad.models';

type Filtro = 'TODAS' | 'PIN' | 'MOVIL' | 'ANULADAS';
/** Bandejas de trabajo de la pantalla (cada una con su contador). */
type Bandeja = 'DIA' | 'REVISAR' | 'CORRECCIONES' | 'RECHAZADAS' | 'DESACUERDOS' | 'ACLARACIONES' | 'MIAS';
const BANDEJAS_URL: Record<string, Bandeja> = {
  dia: 'DIA',
  revisar: 'REVISAR',
  correcciones: 'CORRECCIONES',
  'no-registradas': 'RECHAZADAS',
  desacuerdos: 'DESACUERDOS',
  aclaraciones: 'ACLARACIONES',
  solicitudes: 'MIAS',
};

interface FilaChecada {
  c: Checada;
  estadoTexto: string;
  estadoClase: string;
  metodo: string;
  porRevisar: boolean;
  similitud: Similitud | null;
}

/** Cómo se lee la similitud de una checada facial frente a los umbrales del servidor. */
interface Similitud {
  valor: string;
  clase: 'ok' | 'aviso' | 'error';
  explicacion: string;
  /** Posición del marcador en la barra (0–100 %). */
  posicion: number;
  /** Dónde empiezan la zona "por revisar" y la "automática" en la barra (0–100 %). */
  inicioDudoso: number;
  inicioAutomatica: number;
  dudoso: string;
  coincidencia: string;
}

/** La barra de similitud va de 0.50 a 1.00: abajo de 0.50 nunca se acepta un rostro. */
const BARRA_MIN = 0.5;

function enBarra(v: number): number {
  return Math.round(Math.min(1, Math.max(0, (v - BARRA_MIN) / (1 - BARRA_MIN))) * 100);
}

function similitudDe(score: number | null, u: UmbralesRostro | null): Similitud | null {
  if (score === null || u === null) {
    return null;
  }
  const valor = score.toFixed(2);
  const dudoso = u.dudoso.toFixed(2);
  const coincidencia = u.coincidencia.toFixed(2);
  let clase: Similitud['clase'];
  let explicacion: string;
  if (score >= u.coincidencia) {
    clase = 'ok';
    explicacion = `Desde ${coincidencia} la checada es automática.`;
  } else if (score >= u.dudoso) {
    clase = 'aviso';
    explicacion = `Entre ${dudoso} y ${coincidencia} se registra, pero queda por revisar: confirma con la foto que sea la persona.`;
  } else {
    clase = 'error';
    explicacion = `Abajo de ${dudoso} el rostro no se acepta y la tablet pide PIN.`;
  }
  return {
    valor,
    clase,
    explicacion,
    posicion: enBarra(score),
    inicioDudoso: enBarra(u.dudoso),
    inicioAutomatica: enBarra(u.coincidencia),
    dudoso,
    coincidencia,
  };
}

const METODO: Record<Checada['metodo'], string> = { FACIAL: 'Rostro', PIN: 'PIN + foto', GAFETE: 'Gafete + foto', CORRECCION: 'Corrección' };

/** Gesto de la prueba de vida, como se muestra en la lista. */
const VIDA: Record<'PARPADEO' | 'GIRO' | 'SONRISA', string> = {
  PARPADEO: 'parpadeo',
  GIRO: 'giro',
  SONRISA: 'sonrisa',
};

const REVISION: Record<Checada['estadoRevision'], { texto: string; clase: string }> = {
  AUTOMATICA: { texto: 'Automática', clase: 'ok' },
  POR_REVISAR: { texto: 'Por revisar', clase: 'aviso' },
  CONFIRMADA: { texto: 'Confirmada', clase: 'ok' },
  RECHAZADA: { texto: 'Rechazada', clase: 'error' },
};

@Component({
  selector: 'app-checadas',
  imports: [CorreccionDialogo, CorregirHora, ConsolaIcono, UbicacionChecadaVista],
  templateUrl: './checadas.html',
  styleUrl: './checadas.scss',
})
export class ChecadasPagina implements OnInit {
  private readonly api = inject(PanelApi);
  private readonly avisos = inject(AvisoService);
  private readonly pendientes = inject(PendientesService);
  protected readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);

  private readonly dialogo = viewChild.required(CorreccionDialogo);
  private readonly corregirHora = viewChild.required(CorregirHora);

  /** Revertir una checada de corrección (solo RH): motivo en línea. */
  protected readonly revirtiendo = signal(false);
  protected readonly motivoReversion = signal('');

  protected readonly fecha = signal(hoyIso());
  protected readonly busqueda = signal('');
  protected readonly filtro = signal<Filtro>('TODAS');
  protected readonly delDia = signal<Checada[]>([]);
  protected readonly porRevisar = signal<Checada[]>([]);
  protected readonly correcciones = signal<Correccion[]>([]);
  /** Jefe de área: lo que él ha pedido y cómo va. */
  protected readonly misSolicitudes = signal<Correccion[]>([]);
  /** RH: correcciones con las que el trabajador no estuvo de acuerdo en la tablet. */
  protected readonly desacuerdos = signal<Desacuerdo[]>([]);
  /** Aclaraciones que mandan los empleados desde su portal. */
  protected readonly aclaracionesPortal = signal<Aclaracion[]>([]);
  protected readonly respondiendoId = signal<number | null>(null);
  protected readonly respuesta = signal('');
  protected readonly aclarandoId = signal<number | null>(null);
  protected readonly aclaracion = signal('');
  private readonly privacidadApi = inject(PrivacidadApi);
  private readonly portalRhApi = inject(PortalRhApi);
  /** Usuario con permisos que pide correcciones (no las aplica directo). */
  protected readonly esJefe = computed(
    () => this.auth.rol() === 'JEFE_AREA' && this.auth.puede('CHECADAS_PEDIR') && !this.auth.puede('CHECADAS_CORREGIR'),
  );
  /** Puede aprobar las correcciones que piden otros. */
  protected readonly aprueba = computed(() => !this.auth.esContador() && this.auth.puede('CHECADAS_APROBAR'));
  protected readonly contestaAclaraciones = computed(() => !this.auth.esContador() && this.auth.puede('ACLARACIONES_CONTESTAR'));
  /** Checadas sin conexión que el servidor rechazó al sincronizar y RH no ha atendido. */
  protected readonly rechazadas = signal<ChecadaRechazada[]>([]);
  protected readonly descartandoId = signal<number | null>(null);
  protected readonly notaDescarte = signal('');
  /** Rechazada que se está corrigiendo con el diálogo (al guardar se marca como corregida). */
  private corrigiendo: ChecadaRechazada | null = null;
  protected readonly empleados = signal<EmpleadoResumen[]>([]);
  protected readonly cargando = signal(true);
  protected readonly seleccionada = signal<Checada | null>(null);
  protected readonly comentario = signal('');
  protected readonly enviando = signal(false);
  protected readonly rechazandoId = signal<number | null>(null);
  protected readonly comentarioCorreccion = signal('');

  protected readonly hoy = hoyIso();
  protected readonly bandeja = signal<Bandeja>('DIA');
  protected readonly masAbierto = signal(false);

  protected readonly esHoy = computed(() => this.fecha() >= hoyIso());
  protected readonly fechaTexto = computed(() => {
    const t = fechaLarga(this.fecha());
    return this.esHoy() ? `Hoy, ${t}` : t;
  });

  /** Checadas del día, con los filtros y la búsqueda. */
  protected readonly filas = computed<FilaChecada[]>(() => {
    const f = this.filtro();
    const q = this.busqueda().trim().toLowerCase();
    let lista = this.delDia();
    if (f === 'PIN') {
      lista = lista.filter((c) => c.metodo === 'PIN');
    } else if (f === 'MOVIL') {
      lista = lista.filter((c) => c.movil);
    } else if (f === 'ANULADAS') {
      lista = lista.filter((c) => c.anulada);
    }
    if (q) {
      lista = lista.filter((c) => c.empleado.toLowerCase().includes(q) || c.numeroEmpleado.includes(q) || c.folio.toLowerCase().includes(q));
    }
    const u = this.umbrales();
    return lista.map((c) => aFila(c, u));
  });

  protected readonly conteos = computed(() => {
    const d = this.delDia();
    return {
      todas: d.length,
      pin: d.filter((c) => c.metodo === 'PIN').length,
      movil: d.filter((c) => c.movil).length,
      anuladas: d.filter((c) => c.anulada).length,
    };
  });

  /** Pestañas visibles según el rol, con su contador. */
  protected readonly bandejas = computed(() => {
    const rh = this.auth.esRh();
    const lista: { id: Bandeja; texto: string; n: number; tono: 'neutro' | 'aviso' | 'error'; ver: boolean }[] = [
      { id: 'DIA', texto: 'Del día', n: this.delDia().length, tono: 'neutro', ver: true },
      { id: 'REVISAR', texto: 'Por revisar', n: this.porRevisar().length, tono: 'aviso', ver: rh },
      { id: 'CORRECCIONES', texto: 'Correcciones', n: this.correcciones().length, tono: 'aviso', ver: this.aprueba() },
      { id: 'RECHAZADAS', texto: 'No se registraron', n: this.rechazadas().length, tono: 'error', ver: rh },
      { id: 'DESACUERDOS', texto: 'Desacuerdos', n: this.desacuerdos().length, tono: 'error', ver: rh },
      { id: 'ACLARACIONES', texto: 'Aclaraciones del portal', n: this.aclaracionesPortal().length, tono: 'aviso', ver: this.contestaAclaraciones() },
      { id: 'MIAS', texto: 'Mis solicitudes', n: this.misSolicitudes().filter((c) => c.estado === 'SOLICITADA').length, tono: 'aviso', ver: this.auth.rol() === 'JEFE_AREA' && this.auth.puede('CHECADAS_PEDIR') },
    ];
    return lista.filter((b) => b.ver);
  });

  // ---------- Revisión rápida ----------

  /** Cola de revisión: las más viejas primero. */
  protected readonly cola = computed<FilaChecada[]>(() => {
    const u = this.umbrales();
    return [...this.porRevisar()].sort((a, b) => a.tsChecada.localeCompare(b.tsChecada)).map((c) => aFila(c, u));
  });
  protected readonly revId = signal<number | null>(null);
  protected readonly revIndice = computed(() => {
    const l = this.cola();
    const i = l.findIndex((f) => f.c.checadaId === this.revId());
    return l.length === 0 ? -1 : i < 0 ? 0 : i;
  });
  protected readonly revActual = computed(() => {
    const i = this.revIndice();
    return i < 0 ? null : this.cola()[i];
  });
  private readonly campoComentarioRev = viewChild<ElementRef<HTMLTextAreaElement>>('comentarioRev');

  protected readonly detalle = computed(() => {
    const c = this.seleccionada();
    return c ? aFila(c, this.umbrales()) : null;
  });

  /** Umbrales del reconocimiento facial (para explicar la similitud de cada checada). */
  protected readonly umbrales = signal<UmbralesRostro | null>(null);

  ngOnInit(): void {
    const pedida = BANDEJAS_URL[this.route.snapshot.queryParamMap.get('bandeja') ?? ''];
    if (pedida) {
      this.bandeja.set(pedida);
    }
    const fecha = this.route.snapshot.queryParamMap.get('fecha');
    if (fecha && /^\d{4}-\d{2}-\d{2}$/.test(fecha) && fecha <= hoyIso()) {
      this.fecha.set(fecha);
      this.bandeja.set('DIA');
    }
    void this.cargar();
    void this.cargarEmpleados();
    void this.api.umbralesRostro().then((u) => this.umbrales.set(u)).catch(() => undefined);
  }

  protected cambiarFecha(valor: string): void {
    if (!valor) {
      return;
    }
    this.fecha.set(valor > hoyIso() ? hoyIso() : valor);
    void this.cargar();
  }

  protected moverDia(dias: number): void {
    this.cambiarFecha(sumarDias(this.fecha(), dias));
  }

  protected irHoy(): void {
    this.cambiarFecha(hoyIso());
  }

  protected elegirBandeja(b: Bandeja): void {
    this.bandeja.set(b);
    this.masAbierto.set(false);
    this.comentario.set('');
  }

  // ---------- Revisión rápida: botones y teclado ----------

  protected elegirEnCola(f: FilaChecada): void {
    this.revId.set(f.c.checadaId);
    this.comentario.set('');
  }

  protected moverEnCola(paso: number): void {
    const l = this.cola();
    if (l.length === 0) {
      return;
    }
    const i = Math.min(l.length - 1, Math.max(0, this.revIndice() + paso));
    this.revId.set(l[i].c.checadaId);
    this.comentario.set('');
  }

  /** Confirma o rechaza la checada de la cola y pasa sola a la siguiente. */
  protected async revisarEnCola(estado: 'CONFIRMADA' | 'RECHAZADA'): Promise<void> {
    const f = this.revActual();
    if (!f || this.enviando()) {
      return;
    }
    const comentario = this.comentario().trim();
    if (estado === 'RECHAZADA' && comentario.length < 5) {
      this.avisos.info('Para rechazar, escribe el motivo (al menos 5 caracteres).');
      this.campoComentarioRev()?.nativeElement.focus();
      return;
    }
    const l = this.cola();
    const i = this.revIndice();
    const siguiente = l[i + 1]?.c.checadaId ?? l[i - 1]?.c.checadaId ?? null;
    this.enviando.set(true);
    try {
      const r = await this.api.revisar(f.c.checadaId, estado, comentario || null);
      this.avisos.ok(mensajeDe(r, estado === 'CONFIRMADA' ? 'Checada confirmada.' : 'Checada rechazada.'));
      this.porRevisar.update((x) => x.filter((c) => c.checadaId !== f.c.checadaId));
      this.revId.set(siguiente);
      this.comentario.set('');
      void this.pendientes.refrescar();
      void this.recargarDia();
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.enviando.set(false);
    }
  }

  @HostListener('document:keydown', ['$event'])
  protected alTeclear(e: KeyboardEvent): void {
    if (this.bandeja() !== 'REVISAR' || e.ctrlKey || e.metaKey || e.altKey) {
      return;
    }
    const el = e.target as HTMLElement | null;
    if (el && (el.tagName === 'INPUT' || el.tagName === 'TEXTAREA' || el.tagName === 'SELECT' || el.isContentEditable)) {
      return;
    }
    if (document.querySelector('dialog[open]')) {
      return;
    }
    const k = e.key.toLowerCase();
    if (k === 'c') {
      e.preventDefault();
      void this.revisarEnCola('CONFIRMADA');
    } else if (k === 'r') {
      e.preventDefault();
      void this.revisarEnCola('RECHAZADA');
    } else if (k === 'j' || e.key === 'ArrowDown') {
      e.preventDefault();
      this.moverEnCola(1);
    } else if (k === 'k' || e.key === 'ArrowUp') {
      e.preventDefault();
      this.moverEnCola(-1);
    }
  }

  private async recargarDia(): Promise<void> {
    try {
      this.delDia.set(await this.api.checadasDelDia(this.fecha()));
    } catch {
      // Se actualiza en la siguiente carga completa.
    }
  }

  protected elegirFiltro(f: Filtro): void {
    this.filtro.set(f);
  }

  protected seleccionar(c: Checada): void {
    this.seleccionada.set(c);
    this.comentario.set('');
    this.revirtiendo.set(false);
  }

  protected async cargar(): Promise<void> {
    this.cargando.set(true);
    try {
      const rh = this.auth.esRh();
      const jefe = this.auth.rol() === 'JEFE_AREA' && this.auth.puede('CHECADAS_PEDIR');
      const aprueba = this.aprueba();
      const [dia, cola, corr, rech, mias, desac, acl] = await Promise.all([
        this.api.checadasDelDia(this.fecha()),
        rh ? this.api.checadasPorRevisar() : Promise.resolve<Checada[]>([]),
        aprueba ? this.api.correcciones('SOLICITADA') : Promise.resolve<Correccion[]>([]),
        rh ? this.api.checadasRechazadas().catch(() => []) : Promise.resolve<ChecadaRechazada[]>([]),
        jefe ? this.api.correcciones().catch(() => []) : Promise.resolve<Correccion[]>([]),
        rh ? this.privacidadApi.desacuerdos().catch(() => []) : Promise.resolve<Desacuerdo[]>([]),
        this.contestaAclaraciones()
          ? this.portalRhApi.aclaraciones('PENDIENTE').catch(() => [])
          : Promise.resolve<Aclaracion[]>([]),
      ]);
      this.desacuerdos.set(desac);
      this.aclaracionesPortal.set(acl);
      // Con permiso de aprobar, el servidor manda las de toda su gente: aquí solo las que pidió él.
      const yo = this.auth.usuario()?.correo ?? '';
      this.misSolicitudes.set(mias.filter((c) => !aprueba || c.solicitadoPor === yo).slice(0, 15));
      this.delDia.set(dia);
      this.porRevisar.set(cola);
      this.correcciones.set(corr);
      this.rechazadas.set(rech);
      this.mantenerSeleccion(dia, cola);
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.cargando.set(false);
    }
  }

  protected async revisar(estado: 'CONFIRMADA' | 'RECHAZADA'): Promise<void> {
    const c = this.seleccionada();
    if (!c) {
      return;
    }
    const comentario = this.comentario().trim();
    if (estado === 'RECHAZADA' && comentario.length < 5) {
      this.avisos.info('Para rechazar, escribe el motivo (al menos 5 caracteres).');
      return;
    }
    this.enviando.set(true);
    try {
      const r = await this.api.revisar(c.checadaId, estado, comentario || null);
      this.avisos.ok(mensajeDe(r));
      this.seleccionada.set(r.data ?? null);
      await this.cargar();
      void this.pendientes.refrescar();
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.enviando.set(false);
    }
  }

  protected async resolverCorreccion(c: Correccion, aprobar: boolean): Promise<void> {
    const comentario = this.comentarioCorreccion().trim();
    if (!aprobar && comentario.length < 5) {
      this.avisos.info('Para rechazar, escribe el motivo (al menos 5 caracteres).');
      return;
    }
    this.enviando.set(true);
    try {
      const r = await this.api.resolverCorreccion(c.correccionId, aprobar, comentario || null);
      this.avisos.ok(mensajeDe(r, aprobar ? 'Corrección aprobada.' : 'Corrección rechazada.'));
      this.rechazandoId.set(null);
      this.comentarioCorreccion.set('');
      await this.cargar();
      void this.pendientes.refrescar();
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.enviando.set(false);
    }
  }

  protected empezarRechazo(c: Correccion): void {
    this.rechazandoId.set(c.correccionId);
    this.comentarioCorreccion.set('');
  }

  protected cancelarRechazo(): void {
    this.rechazandoId.set(null);
  }

  protected async verificarCadena(): Promise<void> {
    this.masAbierto.set(false);
    try {
      const r = await this.api.verificarCadena();
      if (r.data?.integra) {
        this.avisos.ok(mensajeDe(r));
      } else {
        this.avisos.error(new UiApiError(409, mensajeDe(r)));
      }
    } catch (e) {
      this.avisos.error(e);
    }
  }

  protected nuevaCorreccion(): void {
    this.corrigiendo = null;
    this.dialogo().abrirAlta();
  }

  /** Corrección directa: RH o contador. */
  protected agregarDirecto(): void {
    this.corregirHora().abrirAlta();
  }

  protected corregir(c: Checada): void {
    this.corregirHora().abrirCorreccion(c);
  }

  protected async alCorregirHora(): Promise<void> {
    this.seleccionada.set(null);
    await this.cargar();
    void this.pendientes.refrescar();
  }

  protected async revertir(c: Checada): Promise<void> {
    const motivo = this.motivoReversion().trim();
    if (motivo.length < 5) {
      this.avisos.info('Escribe por qué se revierte (al menos 5 caracteres).');
      return;
    }
    this.enviando.set(true);
    try {
      const r = await this.api.revertirCorreccion(c.checadaId, motivo);
      this.avisos.ok(mensajeDe(r, 'Corrección revertida.'));
      this.revirtiendo.set(false);
      this.motivoReversion.set('');
      this.seleccionada.set(null);
      await this.cargar();
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.enviando.set(false);
    }
  }

  /** Jefe de área: pide el cambio de hora a RH. */
  protected pedirCambio(c: Checada): void {
    this.corrigiendo = null;
    this.dialogo().abrirCambio(c);
  }

  protected enteradoTexto(e: Checada['enterado']): { texto: string; clase: string } | null {
    switch (e) {
      case 'DE_ACUERDO':
        return { texto: 'Trabajador de acuerdo', clase: 'ok' };
      case 'DESACUERDO':
        return { texto: 'Trabajador en desacuerdo', clase: 'error' };
      case 'ACLARADO':
        return { texto: 'Desacuerdo aclarado', clase: 'neutro' };
      case 'PENDIENTE':
        return { texto: 'El trabajador aún no lo ve', clase: 'aviso' };
      default:
        return null;
    }
  }

  protected async aclarar(d: Desacuerdo): Promise<void> {
    const texto = this.aclaracion().trim();
    if (texto.length < 5) {
      this.avisos.info('Escribe cómo se aclaró (al menos 5 caracteres).');
      return;
    }
    this.enviando.set(true);
    try {
      const r = await this.privacidadApi.aclarar(d.correccionId, texto);
      this.avisos.ok(mensajeDe(r, 'Aclaración registrada.'));
      this.aclarandoId.set(null);
      this.aclaracion.set('');
      await this.cargar();
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.enviando.set(false);
    }
  }

  /** Contesta la aclaración de un empleado; la ve en Solicitudes de su portal. */
  protected async responderAclaracion(a: Aclaracion): Promise<void> {
    const texto = this.respuesta().trim();
    if (texto.length < 2) {
      this.avisos.info('Escribe la respuesta para el empleado.');
      return;
    }
    this.enviando.set(true);
    try {
      const r = await this.portalRhApi.responder(a.aclaracionId, texto);
      this.avisos.ok(mensajeDe(r, 'Respuesta enviada.'));
      this.respondiendoId.set(null);
      this.respuesta.set('');
      await this.cargar();
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.enviando.set(false);
    }
  }

  /** Abre el día de la aclaración en "Del día" para revisar sus checadas. */
  protected verDiaAclaracion(a: Aclaracion): void {
    this.elegirBandeja('DIA');
    this.cambiarFecha(a.fecha);
  }

  protected fechaAclaracion(a: Aclaracion): string {
    return fechaLarga(a.fecha);
  }

  /** Texto de una corrección en las listas. */
  protected descripcion(c: Correccion): string {
    const tipo = c.tipoChecada === 'ENTRADA' ? 'entrada' : 'salida';
    if (c.tipo === 'ANULACION') {
      return 'Anular ' + c.folioAnulado;
    }
    return c.folioReemplazado ? `Cambiar ${c.folioReemplazado} (${tipo})` : 'Alta de ' + tipo;
  }

  protected anular(c: Checada): void {
    this.corrigiendo = null;
    this.dialogo().abrirAnulacion(c);
  }

  protected async alGuardarCorreccion(): Promise<void> {
    const r = this.corrigiendo;
    this.corrigiendo = null;
    if (r) {
      try {
        await this.api.atenderRechazada(r.checadaRechazadaId, 'CORREGIDA', 'Se solicitó la corrección desde el panel.');
      } catch (e) {
        this.avisos.error(e);
      }
    }
    await this.cargar();
    void this.pendientes.refrescar();
  }

  protected alCancelarCorreccion(): void {
    this.corrigiendo = null;
  }

  // ---------- Checadas sin conexión rechazadas ----------

  protected readonly VIDA = VIDA;

  /** Intento que no pasó la prueba de vida (no es una checada sin conexión rechazada). */
  protected esPruebaVida(r: ChecadaRechazada): boolean {
    return r.motivo.startsWith('No pasó la prueba de vida');
  }

  protected esFueraDeZona(r: ChecadaRechazada): boolean {
    return r.motivo.startsWith('Intentó checar fuera de la zona');
  }

  protected nombreRechazada(r: ChecadaRechazada): string {
    if (r.empleado) {
      return `${r.empleado} · ${r.numeroEmpleado}`;
    }
    return r.numeroEmpleado ? `Número ${r.numeroEmpleado} (no existe o está inactivo)` : 'Empleado no identificado';
  }

  protected momentoRechazada(r: ChecadaRechazada): string {
    const [fecha, hora] = r.fechaHoraLocal.split('T');
    return `${fechaLarga(fecha)} · ${hora}`;
  }

  /** Abre el alta de corrección con el empleado, la hora y el motivo de la tablet. */
  protected corregirRechazada(r: ChecadaRechazada): void {
    this.corrigiendo = r;
    this.descartandoId.set(null);
    this.dialogo().abrirAltaCon({
      empleadoId: r.empleadoId,
      fechaHora: r.fechaHoraLocal,
      motivo: `Checada sin conexión en ${r.dispositivo} rechazada al sincronizar: ${r.motivo}`.slice(0, 500),
    });
  }

  protected empezarDescarte(r: ChecadaRechazada): void {
    this.descartandoId.set(r.checadaRechazadaId);
    this.notaDescarte.set('');
  }

  protected cancelarDescarte(): void {
    this.descartandoId.set(null);
  }

  protected async descartar(r: ChecadaRechazada): Promise<void> {
    const nota = this.notaDescarte().trim();
    if (nota.length < 5) {
      this.avisos.info('Para descartarla, escribe el motivo (al menos 5 caracteres).');
      return;
    }
    this.enviando.set(true);
    try {
      const res = await this.api.atenderRechazada(r.checadaRechazadaId, 'DESCARTADA', nota);
      this.avisos.ok(mensajeDe(res, 'Checada rechazada descartada.'));
      this.descartandoId.set(null);
      this.rechazadas.update((l) => l.filter((x) => x.checadaRechazadaId !== r.checadaRechazadaId));
      void this.pendientes.refrescar();
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.enviando.set(false);
    }
  }

  protected readonly gravedadUbicacion = gravedadUbicacion;
  protected readonly metrosTexto = metrosTexto;

  /** Abre la ubicación de una checada móvil en el mapa (pestaña nueva). */
  protected mapaUrl(u: UbicacionChecada): string {
    return `https://www.google.com/maps/search/?api=1&query=${u.latitud},${u.longitud}`;
  }

  protected redondear(n: number): number {
    return Math.round(n);
  }

  protected leerValor(e: Event): string {
    return (e.target as HTMLInputElement | HTMLTextAreaElement).value;
  }

  private async cargarEmpleados(): Promise<void> {
    try {
      this.empleados.set(await this.api.empleados(true));
    } catch {
      // El diálogo de corrección mostrará la lista vacía.
    }
  }

  /** Después de recargar, conserva la checada elegida (con sus datos nuevos) o elige la primera del día. */
  private mantenerSeleccion(dia: Checada[], cola: Checada[]): void {
    const actual = this.seleccionada();
    const todas = [...dia, ...cola];
    const misma = actual ? todas.find((c) => c.checadaId === actual.checadaId) : undefined;
    this.seleccionada.set(misma ?? dia[0] ?? null);
  }
}

function aFila(c: Checada, u: UmbralesRostro | null): FilaChecada {
  const rev = REVISION[c.estadoRevision];
  return {
    c,
    estadoTexto: c.anulada ? 'Anulada' : rev.texto,
    estadoClase: c.anulada ? 'neutro' : rev.clase,
    metodo: METODO[c.metodo] + (c.sinConexion ? ' · sin conexión' : ''),
    porRevisar: c.estadoRevision === 'POR_REVISAR' && !c.anulada,
    similitud: similitudDe(c.scoreRostro, u),
  };
}
