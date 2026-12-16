import { UiApiError } from '../../../core/api/api.models';
import { Component, computed, DestroyRef, inject, OnInit, signal, viewChild } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { mensajeDe } from '../../../core/api/api-http.service';
import { AvisoService } from '../../../core/ui/aviso.service';
import { Modal } from '../../../shared/modal/modal';
import { ConsolaApi } from '../nucleo/consola.api';
import { ConsolaAuthService } from '../nucleo/consola-auth.service';
import {
  AccesoRh,
  CONCEPTO_TEXTO,
  ConceptoPago,
  EmpresaConsola,
  EmpresaDetalle,
  EquipoConsola,
  ESTADO_PAGO,
  EstadoPago,
  METODO_TEXTO,
  MetodoPago,
  mensualidad,
  Periodicidad,
  Plan,
  PLAN_TEXTO,
  Planes,
  Propiedad,
  CobradoMes,
  planPara,
} from '../nucleo/consola.models';
import { ConsolaIcono } from '../nucleo/consola-icono';
import { fecha, fechaHora, haceCuanto, hoyMas, pesos, pesosCentavos } from '../nucleo/formato-consola';

type Filtro = 'TODAS' | 'VENCIDAS' | 'EN_PRUEBA' | 'SUSPENDIDAS' | 'SIN_PLAN';
type Pestana = 'RESUMEN' | 'PAGOS' | 'EQUIPOS';

const FILTROS: { id: Filtro; texto: string }[] = [
  { id: 'TODAS', texto: 'Todas' },
  { id: 'VENCIDAS', texto: 'Por cobrar' },
  { id: 'EN_PRUEBA', texto: 'En prueba' },
  { id: 'SUSPENDIDAS', texto: 'Suspendidas' },
  { id: 'SIN_PLAN', texto: 'Sin plan' },
];

const ESTADOS_FILTRO: Record<Filtro, EstadoPago[] | null> = {
  TODAS: null,
  VENCIDAS: ['VENCIDO', 'POR_VENCER'],
  EN_PRUEBA: ['EN_PRUEBA'],
  SUSPENDIDAS: ['SUSPENDIDA'],
  SIN_PLAN: ['SIN_PLAN'],
};

const MESES_CORTOS = ['ene', 'feb', 'mar', 'abr', 'may', 'jun', 'jul', 'ago', 'sep', 'oct', 'nov', 'dic'];

/** "1 equipo", "3 equipos"… */
function plural(n: number, uno: string, varios: string): string {
  return `${n} ${n === 1 ? uno : varios}`;
}

/** "Promotora Centro" → "PC". */
function iniciales(nombre: string): string {
  const p = nombre.trim().split(/\s+/).filter((x) => x.length > 2 || /^[A-ZÁÉÍÓÚÑ]/.test(x));
  const base = p.length ? p : nombre.trim().split(/\s+/);
  return ((base[0]?.[0] ?? '') + (base.length > 1 ? base[1][0] : base[0]?.[1] ?? '')).toUpperCase();
}

/** Color estable por empresa para sus iniciales (6 tonos). */
function tono(id: number): string {
  return `t${id % 6}`;
}

interface Fila {
  e: EmpresaConsola;
  iniciales: string;
  tono: string;
  /** "Básico · 2 de 5 empleados · 1 equipo" */
  resumen: string;
  planTexto: string;
  planClase: string;
  limite: string;
  pagoTexto: string;
  pagoClase: string;
  pagoNota: string;
}

function textoPago(e: EmpresaConsola): { texto: string; nota: string } {
  const base = ESTADO_PAGO[e.estadoPago].texto;
  const d = e.diasCobro ?? 0;
  switch (e.estadoPago) {
    case 'VENCIDO':
      return { texto: `Vencido ${-d} ${-d === 1 ? 'día' : 'días'}`, nota: `Desde ${fecha(e.proximoCobro)}` };
    case 'POR_VENCER':
      return { texto: d === 0 ? 'Vence hoy' : `Vence en ${d} ${d === 1 ? 'día' : 'días'}`, nota: `El ${fecha(e.proximoCobro)}` };
    case 'EN_PRUEBA': {
      const faltan = diasHasta(e.pruebaHasta);
      return {
        texto: faltan === null ? base : `${base} · ${faltan <= 0 ? 'último día' : faltan === 1 ? 'falta 1 día' : `faltan ${faltan} días`}`,
        nota: `Termina ${fecha(e.pruebaHasta)}`,
      };
    }
    case 'SUSPENDIDA':
      return {
        texto: base,
        nota: `${e.suspendidaMotivo === 'FALTA_PAGO' ? 'Panel bloqueado por pago · tablets checando' : 'A mano · tablets detenidas'} · ${fecha(e.suspendidaEn)}`,
      };
    case 'SIN_PLAN':
      return { texto: base, nota: 'Asígnale un plan' };
    default:
      return {
        texto: base,
        nota: e.periodicidad === 'ANUAL' ? `Pago anual hasta ${fecha(e.proximoCobro)}` : `Próximo ${fecha(e.proximoCobro)}`,
      };
  }
}

/** Días de hoy a una fecha ISO (negativo si ya pasó); null sin fecha. */
function diasHasta(iso: string | null | undefined): number | null {
  if (!iso) {
    return null;
  }
  const [a, m, d] = iso.slice(0, 10).split('-').map(Number);
  const hoy = new Date();
  const h = new Date(hoy.getFullYear(), hoy.getMonth(), hoy.getDate());
  return Math.round((new Date(a, m - 1, d).getTime() - h.getTime()) / 86_400_000);
}

function limiteTexto(e: EmpresaConsola, p: Planes | null): string {
  if (!e.plan) {
    return '';
  }
  if (e.limiteEmpleados !== null) {
    return e.empleados > e.limiteEmpleados ? `de ${e.limiteEmpleados} · excede` : `de ${e.limiteEmpleados}`;
  }
  const incluidos = p?.empresaIncluidos ?? 15;
  return e.empleados > incluidos ? `${incluidos} + ${e.empleados - incluidos} extra` : `incluye ${incluidos}`;
}

@Component({
  selector: 'app-consola-empresas',
  imports: [ReactiveFormsModule, RouterLink, Modal, ConsolaIcono],
  templateUrl: './consola-empresas.html',
  styleUrl: './consola-empresas.scss',
})
export class ConsolaEmpresas implements OnInit {
  private readonly api = inject(ConsolaApi);
  /** Los botones se muestran según el rol (la API también lo revisa). */
  protected readonly auth = inject(ConsolaAuthService);
  private readonly avisos = inject(AvisoService);
  private readonly fb = inject(FormBuilder).nonNullable;

  protected readonly fecha = fecha;
  protected readonly fechaHora = fechaHora;
  protected readonly pesos = pesos;
  protected readonly pesosCentavos = pesosCentavos;
  protected readonly haceCuanto = haceCuanto;
  protected readonly PLAN_TEXTO = PLAN_TEXTO;
  protected readonly CONCEPTO_TEXTO = CONCEPTO_TEXTO;
  protected readonly METODO_TEXTO = METODO_TEXTO;
  protected readonly filtros = FILTROS;
  protected readonly conceptos = Object.keys(CONCEPTO_TEXTO) as ConceptoPago[];
  protected readonly metodos = Object.keys(METODO_TEXTO) as MetodoPago[];
  protected readonly planesLista: Plan[] = ['BASICO', 'NEGOCIO', 'PYME', 'EMPRESA'];

  protected readonly cargando = signal(true);
  protected readonly empresas = signal<EmpresaConsola[]>([]);
  protected readonly planes = signal<Planes | null>(null);
  protected readonly filtro = signal<Filtro>('TODAS');
  protected readonly busqueda = signal('');
  protected readonly seleccionadaId = signal<number | null>(null);
  protected readonly detalle = signal<EmpresaDetalle | null>(null);
  protected readonly cargandoDetalle = signal(false);
  protected readonly trabajando = signal(false);
  protected readonly acceso = signal<AccesoRh | null>(null);

  private readonly modalPago = viewChild.required<Modal>('modalPago');
  private readonly modalPlan = viewChild.required<Modal>('modalPlan');
  private readonly modalSuspender = viewChild.required<Modal>('modalSuspender');
  private readonly modalAcceso = viewChild.required<Modal>('modalAcceso');
  private readonly modalTitular = viewChild.required<Modal>('modalTitular');
  protected readonly titularNuevo = signal(0);
  protected readonly titularMotivo = signal('');
  protected readonly titularError = signal('');

  protected readonly formPago = this.fb.group({
    fecha: [hoyMas(0), Validators.required],
    concepto: ['MENSUALIDAD' as ConceptoPago, Validators.required],
    monto: [0, [Validators.required, Validators.min(0.01)]],
    metodo: ['TRANSFERENCIA' as MetodoPago, Validators.required],
    referencia: [''],
  });

  protected readonly formPlan = this.fb.group({
    plan: ['PYME' as Plan, Validators.required],
    tablets: [1, [Validators.required, Validators.min(0), Validators.max(50)]],
    periodicidad: ['MENSUAL' as Periodicidad, Validators.required],
    proximoCobro: ['', Validators.required],
    pruebaHasta: [''],
    suspensionAutomatica: [true],
    diasGracia: [15, [Validators.required, Validators.min(0), Validators.max(90)]],
    notas: [''],
  });

  protected readonly filas = computed<Fila[]>(() => {
    const p = this.planes();
    return this.empresas().map((e) => {
      const pago = textoPago(e);
      const empleados = e.limiteEmpleados !== null && e.plan ? `${e.empleados} de ${e.limiteEmpleados} empleados` : plural(e.empleados, 'empleado', 'empleados');
      return {
        e,
        iniciales: iniciales(e.nombre),
        tono: tono(e.empresaId),
        resumen: [e.plan ? PLAN_TEXTO[e.plan] : 'Sin plan', empleados, plural(e.tablets, 'equipo', 'equipos')].join(' · '),
        planTexto: e.plan ? PLAN_TEXTO[e.plan] : 'Sin plan',
        planClase: e.plan === 'EMPRESA' ? 'lila' : e.plan === 'PYME' ? 'info' : e.plan ? 'neutro' : 'aviso',
        limite: limiteTexto(e, p),
        pagoTexto: pago.texto,
        pagoClase: ESTADO_PAGO[e.estadoPago].clase,
        pagoNota: pago.nota,
      };
    });
  });

  protected readonly visibles = computed(() => {
    const f = this.filtro();
    const q = this.busqueda().trim().toLowerCase();
    const quiere = ESTADOS_FILTRO;
    return this.filas().filter((x) => {
      const okFiltro = !quiere[f] || quiere[f]!.includes(x.e.estadoPago);
      const okTexto =
        !q ||
        x.e.nombre.toLowerCase().includes(q) ||
        x.e.razonSocial.toLowerCase().includes(q) ||
        x.e.clave.includes(q) ||
        (x.e.rfc ?? '').toLowerCase().includes(q);
      return okFiltro && okTexto;
    });
  });

  // ---- Rediseño: pestañas, menú ⋯, conteos y tendencia ----

  protected readonly pestana = signal<Pestana>('RESUMEN');
  protected readonly masAbierto = signal(false);
  protected readonly cobrado = signal<CobradoMes[]>([]);

  /** Cuántas empresas hay en cada filtro (se muestra en la pestaña). */
  protected readonly conteos = computed(() => {
    const l = this.empresas();
    const c = {} as Record<Filtro, number>;
    for (const f of FILTROS) {
      const q = ESTADOS_FILTRO[f.id];
      c[f.id] = q ? l.filter((e) => q.includes(e.estadoPago)).length : l.length;
    }
    return c;
  });

  /** Línea de lo cobrado en los últimos 6 meses (puntos para un SVG de 120×32). */
  protected readonly tendencia = computed(() => {
    const m = this.cobrado();
    if (m.length < 2) {
      return null;
    }
    const max = Math.max(...m.map((x) => x.monto), 1);
    const puntos = m.map((x, i) => `${Math.round((i * 120) / (m.length - 1))},${Math.round(30 - (x.monto / max) * 26)}`).join(' ');
    const actual = m[m.length - 1];
    const anterior = m[m.length - 2];
    const mesNombre = (s: string) => MESES_CORTOS[Number(s.slice(5, 7)) - 1] ?? s;
    let nota: string;
    if (anterior.monto > 0) {
      const cambio = Math.round(((actual.monto - anterior.monto) / anterior.monto) * 100);
      nota = `${cambio >= 0 ? '▲' : '▼'} ${Math.abs(cambio)}% cobrado vs. ${mesNombre(anterior.mes)}`;
    } else {
      nota = `${pesos(actual.monto)} cobrado en ${mesNombre(actual.mes)}`;
    }
    return { puntos, nota, sube: actual.monto >= anterior.monto, area: `0,32 ${puntos} 120,32` };
  });

  /** El aviso de cobro del detalle, con su acción. */
  protected readonly cobroSel = computed(() => {
    const e = this.sel();
    if (!e) {
      return null;
    }
    const d = e.diasCobro ?? 0;
    switch (e.estadoPago) {
      case 'VENCIDO':
        return {
          clase: 'error',
          titulo: `Vencido hace ${plural(-d, 'día', 'días')} · ${pesos(e.totalMensual)}`,
          texto: e.suspensionEl ? `Se suspende sola el ${fecha(e.suspensionEl)} si no paga.` : 'La suspensión automática está apagada.',
          pago: true,
        };
      case 'POR_VENCER':
        return {
          clase: 'aviso',
          titulo: `${d === 0 ? 'Vence hoy' : d === 1 ? 'Vence mañana' : `Vence en ${d} días`} · ${pesos(e.totalMensual)}`,
          texto: e.suspensionEl ? `Si no paga, se suspende sola el ${fecha(e.suspensionEl)}.` : `Cobro del ${fecha(e.proximoCobro)}.`,
          pago: true,
        };
      case 'EN_PRUEBA':
        return { clase: 'info', titulo: `En prueba hasta el ${fecha(e.pruebaHasta)}`, texto: `Primer cobro el ${fecha(e.proximoCobro)} por ${pesos(e.totalMensual)}.`, pago: false };
      case 'SUSPENDIDA':
        return {
          clase: 'neutro',
          titulo: e.suspendidaMotivo === 'FALTA_PAGO' ? 'Panel bloqueado por falta de pago' : 'Suspendida a mano',
          texto: e.suspendidaMotivo === 'FALTA_PAGO'
            ? 'Nadie entra a su panel, pero sus tablets y celulares siguen checando. Al registrar el pago se reactiva sola.'
            : 'Nadie entra a su panel y sus tablets y celulares dejan de checar hasta que la reactives. No se borró nada.',
          pago: e.suspendidaMotivo === 'FALTA_PAGO',
        };
      case 'SIN_PLAN':
        return { clase: 'lila', titulo: 'Sin plan', texto: 'Asígnale un plan para empezar a cobrar.', pago: false };
      default:
        return null;
    }
  });

  protected readonly equiposTexto = computed(() => {
    const e = this.sel();
    if (!e) {
      return '';
    }
    if (e.tablets === 0) {
      return 'Sin equipos';
    }
    const partes: string[] = [];
    if (e.tabletsRenta > 0) {
      partes.push(plural(e.tabletsRenta, 'rentado', 'rentados'));
    }
    if (e.equiposPropios > 0) {
      partes.push(plural(e.equiposPropios, 'propio', 'propios'));
    }
    return partes.join(' · ');
  });

  protected readonly selIniciales = computed(() => (this.sel() ? iniciales(this.sel()!.nombre) : ''));
  protected readonly selTono = computed(() => (this.sel() ? tono(this.sel()!.empresaId) : 't0'));
  protected readonly plural = plural;

  protected elegirPestana(p: Pestana): void {
    this.pestana.set(p);
  }

  protected alternarMas(): void {
    this.masAbierto.update((v) => !v);
  }

  /** Acción del menú ⋯: lo cierra y ejecuta. */
  protected desdeMas(accion: () => void): void {
    this.masAbierto.set(false);
    accion();
  }

  protected readonly kpis = computed(() => {
    const l = this.empresas();
    const activas = l.filter((e) => e.activo);
    const porCobrar = l.filter((e) => e.estadoPago === 'VENCIDO' || e.estadoPago === 'POR_VENCER');
    return {
      activas: activas.length,
      enPrueba: l.filter((e) => e.estadoPago === 'EN_PRUEBA').length,
      suspendidas: l.filter((e) => !e.activo).length,
      empleados: l.reduce((s, e) => s + e.empleados, 0),
      cobro: activas.filter((e) => e.estadoPago !== 'EN_PRUEBA').reduce((s, e) => s + e.totalMensual, 0),
      porCobrar: porCobrar.reduce((s, e) => s + e.totalMensual, 0),
      vencidas: l.filter((e) => e.estadoPago === 'VENCIDO').length,
      porVencer: l.filter((e) => e.estadoPago === 'POR_VENCER').length,
    };
  });

  protected readonly sel = computed(() => this.detalle()?.empresa ?? null);

  private readonly route = inject(ActivatedRoute);
  private readonly destroyRef = inject(DestroyRef);

  async ngOnInit(): Promise<void> {
    // El buscador rápido (Ctrl/⌘ + K) abre una empresa con ?empresa=id.
    const pedida = Number(this.route.snapshot.queryParamMap.get('empresa'));
    if (pedida) {
      this.seleccionadaId.set(pedida);
    }
    await this.cargar();
    this.route.queryParamMap.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((q) => {
      const id = Number(q.get('empresa'));
      if (id && id !== this.seleccionadaId()) {
        void this.seleccionar(id);
      }
    });
  }

  protected async cargar(): Promise<void> {
    this.cargando.set(true);
    try {
      const [config, lista] = await Promise.all([this.api.configuracion(), this.api.empresas()]);
      void this.api.cobrado().then((c) => this.cobrado.set(c)).catch(() => undefined);
      this.planes.set(config.planes);
      this.empresas.set(lista);
      const id = this.seleccionadaId() ?? lista.find((e) => e.estadoPago === 'VENCIDO')?.empresaId ?? lista[0]?.empresaId ?? null;
      if (id !== null) {
        await this.seleccionar(id);
      }
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.cargando.set(false);
    }
  }

  protected async seleccionar(id: number): Promise<void> {
    if (id !== this.seleccionadaId()) {
      this.pestana.set('RESUMEN');
    }
    this.masAbierto.set(false);
    this.seleccionadaId.set(id);
    this.cargandoDetalle.set(true);
    try {
      this.detalle.set(await this.api.detalle(id));
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.cargandoDetalle.set(false);
    }
  }

  protected buscar(ev: Event): void {
    this.busqueda.set((ev.target as HTMLInputElement).value);
  }

  // ---- Pago ----

  protected abrirPago(): void {
    const e = this.sel();
    if (!e) {
      return;
    }
    const anual = e.periodicidad === 'ANUAL';
    const p = this.planes();
    const mensual = e.totalMensual;
    this.formPago.reset({
      fecha: hoyMas(0),
      concepto: anual ? 'ANUALIDAD' : 'MENSUALIDAD',
      monto: anual && p ? mensual * p.mesesAnual : mensual,
      metodo: 'TRANSFERENCIA',
      referencia: '',
    });
    this.modalPago().abrir();
  }

  protected cambioConcepto(): void {
    const e = this.sel();
    const p = this.planes();
    if (!e || !p) {
      return;
    }
    const c = this.formPago.controls.concepto.value;
    const monto =
      c === 'MENSUALIDAD' ? e.totalMensual : c === 'ANUALIDAD' ? e.totalMensual * p.mesesAnual : c === 'INSTALACION' ? p.instalacion : 0;
    this.formPago.controls.monto.setValue(monto);
  }

  protected async guardarPago(): Promise<void> {
    const e = this.sel();
    if (!e || this.formPago.invalid) {
      this.formPago.markAllAsTouched();
      return;
    }
    this.trabajando.set(true);
    try {
      const v = this.formPago.getRawValue();
      const r = await this.api.registrarPago(e.empresaId, { ...v, monto: Number(v.monto), referencia: v.referencia.trim() });
      this.modalPago().cerrar();
      this.avisos.ok((r.messages ?? ['Pago registrado.']).join(' '));
      await this.recargarCon(r.data!);
      void this.api.cobrado().then((c) => this.cobrado.set(c)).catch(() => undefined);
    } catch (err) {
      this.avisos.error(err);
    } finally {
      this.trabajando.set(false);
    }
  }

  // ---- Plan ----

  protected abrirPlan(): void {
    const e = this.sel();
    const p = this.planes();
    if (!e) {
      return;
    }
    const sugerido: Plan = !p ? 'PYME' : planPara(p, e.empleados);
    this.formPlan.reset({
      plan: e.plan ?? sugerido,
      // Ya no se captura: la renta sale de los equipos marcados como rentados.
      tablets: e.tabletsCapturadas,
      periodicidad: e.periodicidad ?? 'MENSUAL',
      proximoCobro: e.proximoCobro ?? hoyMas(0),
      pruebaHasta: e.pruebaHasta ?? '',
      suspensionAutomatica: e.suspensionAutomatica,
      diasGracia: e.diasGracia,
      notas: '',
    });
    this.modalPlan().abrir();
  }

  protected totalPlan(): string {
    const e = this.sel();
    const p = this.planes();
    if (!e || !p) {
      return '';
    }
    const v = this.formPlan.getRawValue();
    const m = mensualidad(p, v.plan, e.empleados);
    const t = p.tabletRenta * e.tabletsRenta;
    const equipos = e.tabletsRenta === 1 ? '1 equipo rentado' : `${e.tabletsRenta} equipos rentados`;
    return `${pesos(m)} + ${pesos(t)} de ${equipos} = ${pesos(m + t)} al mes`;
  }

  protected async guardarPlan(): Promise<void> {
    const e = this.sel();
    if (!e || this.formPlan.invalid) {
      this.formPlan.markAllAsTouched();
      return;
    }
    this.trabajando.set(true);
    try {
      const v = this.formPlan.getRawValue();
      const r = await this.api.cambiarSuscripcion(e.empresaId, {
        ...v,
        tablets: Number(v.tablets),
        diasGracia: Number(v.diasGracia),
        pruebaHasta: v.pruebaHasta || null,
        notas: v.notas.trim(),
      });
      this.modalPlan().cerrar();
      const msgs = r.messages ?? ['Plan actualizado.'];
      if (msgs.length > 1) {
        this.avisos.info(msgs.join(' '));
      } else {
        this.avisos.ok(mensajeDe(r));
      }
      await this.recargarCon(r.data!);
    } catch (err) {
      this.avisos.error(err);
    } finally {
      this.trabajando.set(false);
    }
  }

  // ---- Suspender / reactivar ----

  protected abrirSuspender(): void {
    this.modalSuspender().abrir();
  }

  protected async suspender(): Promise<void> {
    const e = this.sel();
    if (!e) {
      return;
    }
    this.trabajando.set(true);
    try {
      const r = await this.api.suspender(e.empresaId);
      this.modalSuspender().cerrar();
      this.avisos.ok(mensajeDe(r));
      await this.recargarCon(r.data!);
    } catch (err) {
      this.avisos.error(err);
    } finally {
      this.trabajando.set(false);
    }
  }

  protected async reactivar(): Promise<void> {
    const e = this.sel();
    if (!e) {
      return;
    }
    this.trabajando.set(true);
    try {
      const r = await this.api.reactivar(e.empresaId);
      const msgs = r.messages ?? ['Empresa reactivada.'];
      if (msgs.length > 1) {
        this.avisos.info(msgs.join(' '));
      } else {
        this.avisos.ok(msgs[0]);
      }
      await this.recargarCon(r.data!);
    } catch (err) {
      this.avisos.error(err);
    } finally {
      this.trabajando.set(false);
    }
  }

  // ---- Titular de la cuenta ----

  protected readonly ACCION_TITULAR: Partial<Record<string, string>> = {
    TITULAR_TRANSFERIDO: 'Transferida por el titular',
    TITULAR_TRANSFERENCIA_SOLICITADA: 'Transferencia solicitada',
    TITULAR_TRANSFERENCIA_CANCELADA: 'Transferencia cancelada',
    TITULAR_TRANSFERENCIA_RECHAZADA: 'Transferencia rechazada',
    TITULAR_REASIGNADO_CONSOLA: 'Reasignado desde la consola',
  };

  protected abrirTitular(): void {
    const t = this.detalle()?.titular;
    const otros = (t?.administradores ?? []).filter((a) => a.usuarioId !== t?.usuarioId);
    this.titularNuevo.set(otros.length === 1 ? otros[0].usuarioId : 0);
    this.titularMotivo.set('');
    this.titularError.set('');
    this.modalTitular().abrir();
  }

  protected leerTexto(ev: Event): string {
    return (ev.target as HTMLInputElement).value;
  }

  protected async reasignarTitular(): Promise<void> {
    const e = this.sel();
    if (!e) {
      return;
    }
    if (!this.titularNuevo()) {
      this.titularError.set('Elige al administrador que será el titular.');
      return;
    }
    if (!this.titularMotivo().trim()) {
      this.titularError.set('Escribe el motivo: queda en la bitácora.');
      return;
    }
    this.trabajando.set(true);
    try {
      const r = await this.api.reasignarTitular(e.empresaId, this.titularNuevo(), this.titularMotivo().trim());
      await this.recargarCon(r.data!);
      this.modalTitular().cerrar();
      this.avisos.ok('Titular reasignado.');
    } catch (err) {
      this.titularError.set(err instanceof UiApiError ? err.message : 'No se pudo reasignar.');
    } finally {
      this.trabajando.set(false);
    }
  }

  /** "laura@x.mx" del JSON de la bitácora ({"titular": "...", "motivo": "..."}). */
  protected detalleTitular(json: string): string {
    try {
      const o = JSON.parse(json) as Record<string, unknown>;
      return [o['titular'] ?? o['propuesto'], o['motivo']].filter((x) => !!x).join(' · ');
    } catch {
      return '';
    }
  }

  // ---- Acceso de RH ----

  protected async restablecerRh(): Promise<void> {
    const e = this.sel();
    if (!e) {
      return;
    }
    if (!confirm(`¿Generar una contraseña temporal nueva para el titular de ${e.nombre}? La actual deja de servir.`)) {
      return;
    }
    this.trabajando.set(true);
    try {
      const r = await this.api.restablecerRh(e.empresaId);
      this.acceso.set(r.data!);
      this.modalAcceso().abrir();
    } catch (err) {
      this.avisos.error(err);
    } finally {
      this.trabajando.set(false);
    }
  }

  protected async copiarAcceso(): Promise<void> {
    const a = this.acceso();
    const e = this.sel();
    if (!a || !e) {
      return;
    }
    const texto = `Panel: ${e.direccionPanel}\nCorreo: ${a.correo}\nContraseña temporal: ${a.contrasenaTemporal}`;
    try {
      await navigator.clipboard.writeText(texto);
      this.avisos.ok('Datos de acceso copiados.');
    } catch {
      this.avisos.info('No se pudo copiar: selecciónalos y cópialos a mano.');
    }
  }

  protected cerrarAcceso(): void {
    this.acceso.set(null);
    this.modalAcceso().cerrar();
  }

  // ---- Equipos: rentados o propios ----

  protected readonly TIPO_EQUIPO: Record<EquipoConsola['tipo'], string> = { TABLET: 'Tablet', CUADRILLA: 'Celular de cuadrilla' };

  /** Lo capturado a mano antes de la V14 no coincide con los equipos marcados como rentados. */
  protected readonly avisoEquipos = computed(() => {
    const e = this.sel();
    if (!e || e.tabletsCapturadas === e.tabletsRenta) {
      return null;
    }
    return `Tenías capturadas ${e.tabletsCapturadas} ${e.tabletsCapturadas === 1 ? 'tablet' : 'tablets'} en renta y hay `
      + `${e.tabletsRenta} ${e.tabletsRenta === 1 ? 'equipo marcado' : 'equipos marcados'} como rentados. `
      + 'Ahora la renta se calcula con los equipos: marca cuáles compró el cliente.';
  });

  protected async cambiarPropiedad(eq: EquipoConsola, ev: Event): Promise<void> {
    const e = this.sel();
    const propiedad = (ev.target as HTMLSelectElement).value as Propiedad;
    if (!e || propiedad === eq.propiedad) {
      return;
    }
    this.trabajando.set(true);
    try {
      const r = await this.api.propiedadEquipo(e.empresaId, eq.dispositivoId, propiedad);
      this.avisos.ok(mensajeDe(r));
      await this.recargarCon(r.data!);
    } catch (err) {
      (ev.target as HTMLSelectElement).value = eq.propiedad;
      this.avisos.error(err);
    } finally {
      this.trabajando.set(false);
    }
  }

  protected async confirmarEquipos(): Promise<void> {
    const e = this.sel();
    if (!e) {
      return;
    }
    this.trabajando.set(true);
    try {
      const r = await this.api.confirmarEquipos(e.empresaId);
      this.avisos.ok(mensajeDe(r));
      await this.recargarCon(r.data!);
    } catch (err) {
      this.avisos.error(err);
    } finally {
      this.trabajando.set(false);
    }
  }

  private async recargarCon(d: EmpresaDetalle): Promise<void> {
    this.detalle.set(d);
    this.empresas.update((l) => l.map((x) => (x.empresaId === d.empresa.empresaId ? d.empresa : x)));
  }

  protected invalidoPago(c: 'fecha' | 'concepto' | 'monto' | 'metodo' | 'referencia'): boolean {
    const x = this.formPago.controls[c];
    return x.invalid && x.touched;
  }

  protected invalidoPlan(c: 'plan' | 'tablets' | 'periodicidad' | 'proximoCobro' | 'diasGracia'): boolean {
    const x = this.formPlan.controls[c];
    return x.invalid && x.touched;
  }
}
