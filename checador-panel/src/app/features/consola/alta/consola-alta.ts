import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { UiApiError } from '../../../core/api/api.models';
import { ZONAS_MX } from '../../../core/models/config.models';
import { AvisoService } from '../../../core/ui/aviso.service';
import { ConsolaApi } from '../nucleo/consola.api';
import { ConsolaIcono } from '../nucleo/consola-icono';
import { EmpresaCreada, mensualidad, Periodicidad, Plan, PLAN_TEXTO, Planes, planPara } from '../nucleo/consola.models';
import { fecha, hoyMas, pesos, primeroDelMesSiguiente } from '../nucleo/formato-consola';
import { environment } from '../../../../environments/environment';

const PATRON_CLAVE = /^[a-z0-9][a-z0-9-]{1,39}$/;
const PATRON_RFC = /^$|^[A-ZÑ&]{3,4}[0-9]{6}[A-Z0-9]{3}$/;

/** "Constructora Mixteca, S.A." → "constructora-mixteca-s-a". */
function aClave(texto: string): string {
  return texto
    .normalize('NFD')
    .replace(/[̀-ͯ]/g, '')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
    .slice(0, 40)
    .replace(/-+$/g, '');
}

/** "Ferretería Jamiltepec" → "FJ". */
function iniciales(nombre: string): string {
  const p = nombre.trim().split(/\s+/).filter((x) => x.length > 2);
  const base = p.length ? p : nombre.trim().split(/\s+/);
  return ((base[0]?.[0] ?? '') + (base.length > 1 ? base[1][0] : base[0]?.[1] ?? '')).toUpperCase() || '?';
}

type EstadoClave = 'vacia' | 'invalida' | 'revisando' | 'libre' | 'ocupada';
type Paso = 1 | 2 | 3;

/** Campos que se revisan antes de pasar al siguiente paso. */
const CAMPOS_PASO: Record<Paso, ('razonSocial' | 'nombreComercial' | 'rfc' | 'zonaHoraria' | 'clave' | 'sucursal' | 'direccion' | 'empleadosEstimados' | 'plan' | 'periodicidad' | 'diasPrueba' | 'inicioOperacion' | 'nombreRh' | 'correoRh')[]> = {
  1: ['razonSocial', 'nombreComercial', 'rfc', 'zonaHoraria', 'clave', 'sucursal', 'direccion'],
  2: ['empleadosEstimados', 'plan', 'periodicidad', 'diasPrueba', 'inicioOperacion'],
  3: ['nombreRh', 'correoRh'],
};

@Component({
  selector: 'app-consola-alta',
  imports: [ReactiveFormsModule, RouterLink, ConsolaIcono],
  templateUrl: './consola-alta.html',
  styleUrl: './consola-alta.scss',
})
export class ConsolaAlta implements OnInit {
  private readonly api = inject(ConsolaApi);
  private readonly avisos = inject(AvisoService);
  private readonly router = inject(Router);
  private readonly ruta = inject(ActivatedRoute);

  protected readonly zonas = ZONAS_MX;
  protected readonly planesLista: Plan[] = ['BASICO', 'NEGOCIO', 'PYME', 'EMPRESA'];
  protected readonly PLAN_TEXTO = PLAN_TEXTO;
  protected readonly pesos = pesos;
  protected readonly fecha = fecha;

  protected readonly planes = signal<Planes | null>(null);
  protected readonly dominio = signal(environment.dominioBase);
  protected readonly estadoClave = signal<EstadoClave>('vacia');
  protected readonly enviando = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly creada = signal<EmpresaCreada | null>(null);
  /** Paso del asistente: 1 Empresa, 2 Plan, 3 Acceso RH. */
  protected readonly paso = signal<Paso>(1);
  protected readonly pasos: { n: Paso; texto: string }[] = [
    { n: 1, texto: 'Empresa' },
    { n: 2, texto: 'Plan' },
    { n: 3, texto: 'Titular' },
  ];
  protected readonly opcionesPrueba = [0, 15, 30];
  private claveTocada = false;
  private ultimaRevision = 0;

  protected readonly form = inject(FormBuilder).nonNullable.group({
    razonSocial: ['', [Validators.required, Validators.maxLength(200)]],
    nombreComercial: ['', Validators.maxLength(120)],
    rfc: ['', Validators.pattern(PATRON_RFC)],
    zonaHoraria: ['America/Mexico_City', Validators.required],
    clave: ['', [Validators.required, Validators.pattern(PATRON_CLAVE)]],
    sucursal: ['Matriz', [Validators.required, Validators.maxLength(120)]],
    direccion: ['', Validators.maxLength(300)],
    empleadosEstimados: [10, [Validators.min(0), Validators.max(5000)]],
    plan: ['PYME' as Plan, Validators.required],
    periodicidad: ['MENSUAL' as Periodicidad, Validators.required],
    diasPrueba: [30],
    /** Por omisión mañana: hoy suele ser la instalación. */
    inicioOperacion: [hoyMas(1)],
    nombreRh: ['', Validators.maxLength(160)],
    correoRh: ['', [Validators.required, Validators.email, Validators.maxLength(160)]],
  });

  private readonly valores = toSignal(this.form.valueChanges, { initialValue: this.form.getRawValue() });

  protected readonly resumen = computed(() => {
    this.valores();
    const p = this.planes();
    const v = this.form.getRawValue();
    if (!p) {
      return null;
    }
    const m = mensualidad(p, v.plan, Number(v.empleadosEstimados) || 0);
    const total = m;
    const prueba = Number(v.diasPrueba) > 0;
    const primerCobro = prueba ? hoyMas(Number(v.diasPrueba) + 1) : primeroDelMesSiguiente();
    return {
      mensualidad: m,
      total,
      pruebaHasta: prueba ? hoyMas(Number(v.diasPrueba)) : null,
      nombre: (v.nombreComercial || v.razonSocial).trim(),
      iniciales: iniciales(v.nombreComercial || v.razonSocial),
      anual: total * p.mesesAnual,
      instalacion: p.instalacion,
      primerCobro,
      prueba,
      inicioOperacion: v.inicioOperacion || null,
    };
  });

  protected readonly planSugerido = computed<Plan | null>(() => {
    this.valores();
    const p = this.planes();
    if (!p) {
      return null;
    }
    const n = Number(this.form.controls.empleadosEstimados.value) || 0;
    return planPara(p, n);
  });

  protected rangoPlan(plan: Plan): string {
    const p = this.planes();
    if (!p) {
      return '';
    }
    switch (plan) {
      case 'BASICO':
        return `Hasta ${p.basicoMax} empleados`;
      case 'NEGOCIO':
        return `De ${p.basicoMax + 1} a ${p.negocioMax} empleados`;
      case 'PYME':
        return `De ${p.negocioMax + 1} a ${p.pymeMax} empleados`;
      default:
        return `${p.pymeMax + 1} o más · incluye ${p.empresaIncluidos}, luego ${pesos(p.empleadoExtra)} c/u`;
    }
  }

  protected precioPlan(plan: Plan): number {
    const p = this.planes();
    if (!p) {
      return 0;
    }
    return mensualidad(p, plan, 0);
  }

  async ngOnInit(): Promise<void> {
    this.prellenarDeSolicitud();
    try {
      const c = await this.api.configuracion();
      this.planes.set(c.planes);
      this.dominio.set(c.dominioBase);
    } catch (e) {
      this.avisos.error(e);
    }
  }

  /**
   * Si viene de Solicitudes ("Dar de alta la empresa"), llena lo que ya sabemos. La razón social se deja
   * igual al nombre para que la corrijan con la de la constancia fiscal.
   */
  private prellenarDeSolicitud(): void {
    const q = this.ruta.snapshot.queryParamMap;
    if (!q.has('solicitud')) {
      return;
    }
    const nombre = (q.get('nombre') ?? '').slice(0, 120);
    const empleados = Number(q.get('empleados'));
    this.form.patchValue({
      nombreComercial: nombre,
      razonSocial: nombre,
      nombreRh: (q.get('contacto') ?? '').slice(0, 160),
      correoRh: (q.get('correo') ?? '').slice(0, 160),
      ...(empleados > 0 && empleados <= 5000 ? { empleadosEstimados: empleados } : {}),
    });
    this.sugerirClave();
  }

  // ---- Asistente ----

  /** Revisa los campos del paso actual; si están bien, avanza. */
  protected siguiente(): void {
    const p = this.paso();
    const malos = CAMPOS_PASO[p].filter((c) => this.form.controls[c].invalid);
    CAMPOS_PASO[p].forEach((c) => this.form.controls[c].markAsTouched());
    if (malos.length > 0) {
      this.error.set('Revisa los campos marcados.');
      return;
    }
    if (p === 1 && (this.estadoClave() === 'ocupada' || this.estadoClave() === 'invalida')) {
      this.error.set('Elige otra dirección para el panel.');
      return;
    }
    this.error.set(null);
    if (p < 3) {
      this.paso.set((p + 1) as Paso);
      window.scrollTo({ top: 0, behavior: 'smooth' });
    }
  }

  protected atras(): void {
    this.error.set(null);
    const p = this.paso();
    if (p > 1) {
      this.paso.set((p - 1) as Paso);
    }
  }

  /** Solo se puede saltar a un paso ya visitado. */
  protected irAPaso(n: Paso): void {
    if (n < this.paso()) {
      this.error.set(null);
      this.paso.set(n);
    }
  }

  protected elegirPlan(p: Plan): void {
    this.form.controls.plan.setValue(p);
  }

  protected elegirPeriodicidad(p: Periodicidad): void {
    this.form.controls.periodicidad.setValue(p);
  }

  protected elegirPrueba(d: number): void {
    this.form.controls.diasPrueba.setValue(d);
  }

  /** Mensaje listo para mandar por WhatsApp con los datos de acceso. */
  protected readonly whatsapp = computed(() => {
    const c = this.creada();
    if (!c) {
      return '';
    }
    const texto =
      `Hola${this.form.controls.nombreRh.value ? ' ' + this.form.controls.nombreRh.value.split(' ')[0] : ''}, ` +
      `ya está listo Presente para ${c.empresa.nombre}.\n\n` +
      `Panel: ${c.empresa.direccionPanel}\nCorreo: ${c.correoRh}\nContraseña temporal: ${c.contrasenaTemporal}\n\n` +
      'Al entrar te pedirá crear tu propia contraseña.';
    return `https://wa.me/?text=${encodeURIComponent(texto)}`;
  });

  /** Mientras no la toquen a mano, la dirección sale del nombre comercial (o de la razón social). */
  protected sugerirClave(): void {
    if (this.claveTocada) {
      return;
    }
    const v = this.form.getRawValue();
    const base = aClave(v.nombreComercial || v.razonSocial);
    this.form.controls.clave.setValue(base);
    void this.revisarClave();
  }

  protected claveEditada(): void {
    this.claveTocada = true;
    const c = this.form.controls.clave;
    c.setValue(c.value.toLowerCase().replace(/[^a-z0-9-]/g, ''), { emitEvent: true });
    void this.revisarClave();
  }

  protected rfcMayusculas(): void {
    const c = this.form.controls.rfc;
    c.setValue(c.value.toUpperCase().trim());
  }

  protected elegirSugerido(): void {
    const s = this.planSugerido();
    if (s) {
      this.form.controls.plan.setValue(s);
    }
  }

  private async revisarClave(): Promise<void> {
    const clave = this.form.controls.clave.value;
    if (!clave) {
      this.estadoClave.set('vacia');
      return;
    }
    if (!PATRON_CLAVE.test(clave)) {
      this.estadoClave.set('invalida');
      return;
    }
    const turno = ++this.ultimaRevision;
    this.estadoClave.set('revisando');
    await new Promise((r) => setTimeout(r, 350));
    if (turno !== this.ultimaRevision) {
      return;
    }
    try {
      const libre = await this.api.claveDisponible(clave);
      if (turno === this.ultimaRevision) {
        this.estadoClave.set(libre ? 'libre' : 'ocupada');
      }
    } catch {
      if (turno === this.ultimaRevision) {
        this.estadoClave.set('vacia');
      }
    }
  }

  protected async crear(): Promise<void> {
    if (this.form.invalid || this.estadoClave() === 'ocupada') {
      this.form.markAllAsTouched();
      // Lleva al primer paso que tiene algo pendiente.
      const conError = ([1, 2, 3] as Paso[]).find((n) => CAMPOS_PASO[n].some((c) => this.form.controls[c].invalid));
      this.paso.set(this.estadoClave() === 'ocupada' ? 1 : (conError ?? this.paso()));
      this.error.set(this.estadoClave() === 'ocupada' ? 'La dirección ya la usa otra empresa.' : 'Revisa los campos marcados.');
      return;
    }
    this.enviando.set(true);
    this.error.set(null);
    try {
      const v = this.form.getRawValue();
      const r = await this.api.crear({
        clave: v.clave,
        razonSocial: v.razonSocial.trim(),
        nombreComercial: v.nombreComercial.trim(),
        rfc: v.rfc.trim(),
        zonaHoraria: v.zonaHoraria,
        sucursal: v.sucursal.trim(),
        direccion: v.direccion.trim(),
        plan: v.plan,
        tablets: 0, // la renta se cobra por los equipos que registre y se marquen como rentados
        periodicidad: v.periodicidad,
        diasPrueba: Number(v.diasPrueba),
        primerCobro: null,
        nombreRh: v.nombreRh.trim(),
        correoRh: v.correoRh.trim().toLowerCase(),
        inicioOperacion: v.inicioOperacion || null,
      });
      this.creada.set(r.data!);
      this.avisos.ok('Empresa creada.');
      window.scrollTo({ top: 0, behavior: 'smooth' });
    } catch (e) {
      this.error.set(e instanceof UiApiError ? e.message : 'No se pudo crear la empresa.');
      if (e instanceof UiApiError && e.fieldErrors['clave']) {
        this.estadoClave.set('ocupada');
      }
    } finally {
      this.enviando.set(false);
    }
  }

  protected async copiar(): Promise<void> {
    const c = this.creada();
    if (!c) {
      return;
    }
    const texto = `Panel: ${c.empresa.direccionPanel}\nCorreo: ${c.correoRh}\nContraseña temporal: ${c.contrasenaTemporal}`;
    try {
      await navigator.clipboard.writeText(texto);
      this.avisos.ok('Datos de acceso copiados.');
    } catch {
      this.avisos.info('No se pudo copiar: selecciónalos y cópialos a mano.');
    }
  }

  protected otra(): void {
    this.creada.set(null);
    this.paso.set(1);
    this.claveTocada = false;
    this.estadoClave.set('vacia');
    this.form.reset();
  }

  protected irAEmpresas(): Promise<boolean> {
    return this.router.navigate(['/consola/empresas']);
  }

  protected verEmpresa(): Promise<boolean> {
    const c = this.creada();
    return this.router.navigate(['/consola/empresas'], c ? { queryParams: { empresa: c.empresa.empresaId } } : {});
  }

  protected invalido(
    c: 'razonSocial' | 'nombreComercial' | 'rfc' | 'clave' | 'sucursal' | 'correoRh' | 'empleadosEstimados',
  ): boolean {
    const x = this.form.controls[c];
    return x.invalid && x.touched;
  }
}
