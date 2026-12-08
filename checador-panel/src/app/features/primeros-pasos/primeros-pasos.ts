import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { ConfigApi } from '../../core/data/config.api';
import { ClavePaso, PASOS_INICIALES, PrimerosPasos, PrimerosPasosApi } from '../../core/data/primeros-pasos.api';
import { tipoJornada, TIPOS_JORNADA } from '../../core/ley/tipo-jornada';
import { CodigoVinculacion, Empresa, JORNADA_MAX_POR_ANIO, ZONAS_MX } from '../../core/models/config.models';
import { Turno } from '../../core/models/empleado.models';
import { Sucursal } from '../../core/models/panel.models';
import { AvisoService } from '../../core/ui/aviso.service';
import { ConsolaIcono } from '../consola/nucleo/consola-icono';
import { Marca } from '../../shared/marca/marca';

type Vista = 'BIENVENIDA' | 'PASO' | 'LISTO';

const DIAS = [
  { n: 1, letra: 'L', nombre: 'lunes' },
  { n: 2, letra: 'M', nombre: 'martes' },
  { n: 3, letra: 'M', nombre: 'miércoles' },
  { n: 4, letra: 'J', nombre: 'jueves' },
  { n: 5, letra: 'V', nombre: 'viernes' },
  { n: 6, letra: 'S', nombre: 'sábado' },
  { n: 7, letra: 'D', nombre: 'domingo' },
];
const RFC = /^[A-ZÑ&]{3,4}[0-9]{6}[A-Z0-9]{3}$/;
const CLAVE_EQUIPO = /^[A-Z0-9-]{2,20}$/;

/**
 * Guía de primeros pasos para una empresa nueva. Usa las mismas APIs que Configuración, Turnos y Tablets:
 * no guarda nada propio, y cada paso se da por hecho con lo que ya existe.
 */
@Component({
  selector: 'app-primeros-pasos',
  imports: [RouterLink, ConsolaIcono, Marca],
  templateUrl: './primeros-pasos.html',
  styleUrl: './primeros-pasos.scss',
})
export class PrimerosPasosPagina implements OnInit {
  private readonly guia = inject(PrimerosPasosApi);
  private readonly config = inject(ConfigApi);
  private readonly auth = inject(AuthService);
  private readonly avisos = inject(AvisoService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  protected readonly PASOS = PASOS_INICIALES;
  protected readonly DIAS = DIAS;
  protected readonly ZONAS = ZONAS_MX;

  protected readonly vista = signal<Vista>('PASO');
  protected readonly estado = signal<PrimerosPasos | null>(null);
  protected readonly indice = signal(0);
  protected readonly cargando = signal(true);
  protected readonly guardando = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly pasoActual = computed(() => PASOS_INICIALES[this.indice()]);
  protected readonly completo = (clave: ClavePaso) => this.estado()?.pasos.find((p) => p.clave === clave)?.completo ?? false;
  protected readonly cantidad = (clave: ClavePaso) => this.estado()?.pasos.find((p) => p.clave === clave)?.cantidad ?? 0;
  protected readonly nombreEmpresa = computed(() => this.empresa()?.nombreComercial || this.empresa()?.razonSocial || '');

  // --- Paso 1: empresa
  protected readonly empresa = signal<Empresa | null>(null);
  protected readonly razonSocial = signal('');
  protected readonly nombreComercial = signal('');
  protected readonly rfc = signal('');
  protected readonly zona = signal('America/Mexico_City');

  // --- Paso 2: sucursal
  protected readonly sucursales = signal<Sucursal[]>([]);
  protected readonly sucursalId = signal<number | null>(null);
  protected readonly sucursalNombre = signal('Matriz');
  protected readonly direccion = signal('');

  // --- Paso 3: turno
  protected readonly turnos = signal<Turno[]>([]);
  protected readonly agregarOtroTurno = signal(false);
  protected readonly turnoNombre = signal('Matutino');
  protected readonly entrada = signal('09:00');
  protected readonly salida = signal('18:00');
  protected readonly dias = signal<number[]>([1, 2, 3, 4, 5]);
  protected readonly tolerancia = signal(10);
  protected readonly comida = signal(60);

  // --- Paso 5: equipo
  protected readonly equipoClave = signal('TAB-01');
  protected readonly equipoNombre = signal('Tablet de la entrada');
  protected readonly equipoSucursalId = signal<number | null>(null);
  protected readonly codigo = signal<CodigoVinculacion | null>(null);

  /** Vista previa de la jornada: tipo (art. 60), horas al día y a la semana contra el máximo de la ley. */
  protected readonly jornada = computed(() => {
    const e = minutos(this.entrada());
    const s = minutos(this.salida());
    if (e === null || s === null) {
      return null;
    }
    let dur = s - e;
    if (dur <= 0) {
      dur += 24 * 60;
    }
    const trabajo = Math.max(dur - this.comida(), 0);
    const tipo = tipoJornada(e, s);
    const maxDia = TIPOS_JORNADA[tipo].maxMinutos;
    const semana = (trabajo * this.dias().length) / 60;
    const hoy = new Date().toISOString().slice(0, 10);
    const maxSemana = [...JORNADA_MAX_POR_ANIO].reverse().find((x) => x.desde <= hoy)?.horas ?? 48;
    return {
      tipo: TIPOS_JORNADA[tipo].etiqueta.toLowerCase(),
      horasDia: trabajo / 60,
      horasSemana: semana,
      maxDia: maxDia / 60,
      maxSemana,
      excede: trabajo > maxDia || semana > maxSemana,
    };
  });

  async ngOnInit(): Promise<void> {
    await this.refrescar();
    const pedido = (this.route.snapshot.queryParamMap.get('paso') ?? '').toUpperCase();
    const i = PASOS_INICIALES.findIndex((p) => p.clave === pedido);
    if (i >= 0) {
      this.irA(i);
    } else if (!this.guia.bienvenidaVista(this.empresaId())) {
      this.vista.set('BIENVENIDA');
    } else {
      this.irAlSiguiente(-1);
    }
    this.cargando.set(false);
  }

  // ---------------------------------------------------------------- navegación

  protected empezar(): void {
    this.guia.marcarBienvenida(this.empresaId());
    this.irAlSiguiente(-1);
  }

  protected despues(): void {
    this.guia.marcarBienvenida(this.empresaId());
    void this.router.navigate(['/en-vivo']);
  }

  protected irA(i: number): void {
    this.indice.set(i);
    this.vista.set('PASO');
    this.error.set(null);
    this.agregarOtroTurno.set(false);
    this.codigo.set(null);
    void this.router.navigate([], { queryParams: { paso: PASOS_INICIALES[i].clave.toLowerCase() }, replaceUrl: true });
  }

  protected atras(): void {
    if (this.indice() > 0) {
      this.irA(this.indice() - 1);
    }
  }

  /** Al siguiente paso que falte, después de `desde`; si no falta ninguno, a la pantalla de listo. */
  protected irAlSiguiente(desde = this.indice()): void {
    const e = this.estado();
    const pasos = PASOS_INICIALES.map((p, i) => ({ i, completo: e?.pasos.find((x) => x.clave === p.clave)?.completo ?? false }));
    const siguiente = pasos.find((p) => p.i > desde && !p.completo) ?? pasos.find((p) => !p.completo);
    if (siguiente) {
      this.irA(siguiente.i);
    } else {
      this.vista.set('LISTO');
      void this.router.navigate([], { queryParams: {}, replaceUrl: true });
    }
  }

  protected terminar(): void {
    void this.router.navigate(['/en-vivo']);
  }

  // ---------------------------------------------------------------- datos

  private empresaId(): number | null {
    return this.auth.usuario()?.empresaId ?? null;
  }

  private async refrescar(): Promise<void> {
    try {
      const [estado, empresa, sucursales, turnos] = await Promise.all([
        this.guia.estado(),
        this.config.empresa(),
        this.config.sucursales(),
        this.config.turnos(),
      ]);
      this.estado.set(estado);
      this.empresa.set(empresa);
      this.razonSocial.set(empresa.razonSocial ?? '');
      this.nombreComercial.set(empresa.nombreComercial ?? '');
      this.rfc.set(empresa.rfc ?? '');
      this.zona.set(empresa.zonaHoraria || 'America/Mexico_City');
      const activas = sucursales.filter((s) => s.activo);
      this.sucursales.set(activas);
      const primera = activas[0] ?? null;
      this.sucursalId.set(primera?.sucursalId ?? null);
      this.sucursalNombre.set(primera?.nombre ?? 'Matriz');
      this.direccion.set(primera?.direccion ?? '');
      this.equipoSucursalId.set(this.equipoSucursalId() ?? primera?.sucursalId ?? null);
      this.turnos.set(turnos.filter((t) => t.activo !== false));
    } catch (e) {
      this.avisos.error(e);
    }
  }

  private async refrescarEstado(): Promise<void> {
    try {
      this.estado.set(await this.guia.estado());
    } catch {
      // el avance se vuelve a pedir al regresar
    }
  }

  // ---------------------------------------------------------------- guardar cada paso

  protected async guardarEmpresa(): Promise<void> {
    const rfc = this.rfc().trim().toUpperCase();
    if (!this.razonSocial().trim()) {
      this.error.set('Escribe la razón social.');
      return;
    }
    if (!RFC.test(rfc)) {
      this.error.set('El RFC debe tener 12 o 13 caracteres, como aparece en tu constancia (ej. PCE180101AB1).');
      return;
    }
    await this.guardar(async () => {
      await this.config.guardarEmpresa({
        razonSocial: this.razonSocial().trim(),
        nombreComercial: this.nombreComercial().trim() || null,
        rfc,
        zonaHoraria: this.zona(),
        avisoPrivacidadUrl: this.empresa()?.avisoPrivacidadUrl ?? null,
      });
      this.empresa.set(await this.config.empresa());
    });
  }

  protected async guardarSucursal(): Promise<void> {
    if (!this.sucursalNombre().trim() || !this.direccion().trim()) {
      this.error.set('Escribe el nombre y la dirección de la sucursal.');
      return;
    }
    await this.guardar(async () => {
      const actual = this.sucursales().find((s) => s.sucursalId === this.sucursalId());
      await this.config.guardarSucursal(this.sucursalId(), {
        nombre: this.sucursalNombre().trim(),
        direccion: this.direccion().trim(),
        zonaHoraria: actual?.zonaHoraria ?? null,
        registroPatronalId: actual?.registroPatronalId ?? null,
      });
      const activas = (await this.config.sucursales()).filter((s) => s.activo);
      this.sucursales.set(activas);
      this.sucursalId.set(this.sucursalId() ?? activas[0]?.sucursalId ?? null);
      this.equipoSucursalId.set(this.equipoSucursalId() ?? activas[0]?.sucursalId ?? null);
    });
  }

  protected async guardarTurno(): Promise<void> {
    const j = this.jornada();
    if (!this.turnoNombre().trim() || !j) {
      this.error.set('Escribe el nombre del turno y sus horas de entrada y salida.');
      return;
    }
    if (this.dias().length === 0) {
      this.error.set('Elige al menos un día de trabajo.');
      return;
    }
    await this.guardar(async () => {
      await this.config.crearTurno({
        nombre: this.turnoNombre().trim(),
        horaEntrada: this.entrada(),
        horaSalida: this.salida(),
        toleranciaMin: this.tolerancia(),
        comidaMin: this.comida(),
        diasLaborables: [...this.dias()].sort(),
      });
      this.turnos.set((await this.config.turnos()).filter((t) => t.activo !== false));
      this.agregarOtroTurno.set(false);
    });
  }

  protected async crearEquipo(): Promise<void> {
    const clave = this.equipoClave().trim().toUpperCase();
    if (!CLAVE_EQUIPO.test(clave)) {
      this.error.set('La clave del equipo lleva solo letras, números y guiones (ej. TAB-01).');
      return;
    }
    const sucursalId = this.equipoSucursalId();
    if (!sucursalId) {
      this.error.set('Primero guarda la sucursal (paso 2).');
      return;
    }
    this.guardando.set(true);
    this.error.set(null);
    try {
      const r = await this.config.crearDispositivo({
        codigo: clave,
        nombre: this.equipoNombre().trim() || null,
        sucursalId,
        tipo: 'TABLET',
      });
      this.codigo.set(r.data ?? null);
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.guardando.set(false);
    }
  }

  /** "Ya lo vinculé": vuelve a revisar y, si ya quedó, sigue. */
  protected async revisarEquipo(): Promise<void> {
    await this.refrescarEstado();
    if (this.completo('EQUIPO')) {
      this.avisos.ok('Equipo vinculado.');
      this.irAlSiguiente();
    } else {
      this.error.set('Todavía no aparece vinculado. Escribe el código en la app Presente de la tablet y vuelve a intentar.');
    }
  }

  /** Pasos que se hacen en otra pantalla (empleados, acuerdo): al volver se revisa el avance. */
  protected async revisarYSeguir(): Promise<void> {
    await this.refrescarEstado();
    this.irAlSiguiente();
  }

  private async guardar(accion: () => Promise<void>): Promise<void> {
    this.guardando.set(true);
    this.error.set(null);
    try {
      await accion();
      await this.refrescarEstado();
      this.avisos.ok('Guardado.');
      this.irAlSiguiente();
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.guardando.set(false);
    }
  }

  // ---------------------------------------------------------------- ayudas de formulario

  protected leer(ev: Event): string {
    return (ev.target as HTMLInputElement | HTMLSelectElement).value;
  }

  protected numero(ev: Event): number {
    const n = Number(this.leer(ev));
    return Number.isFinite(n) ? n : 0;
  }

  protected cambiarDia(n: number): void {
    const d = this.dias();
    this.dias.set(d.includes(n) ? d.filter((x) => x !== n) : [...d, n]);
  }

  protected horas(h: number): string {
    return Number.isInteger(h) ? `${h} h` : `${h.toFixed(1)} h`;
  }

  protected expiraTexto(iso: string): string {
    return new Date(iso).toLocaleTimeString('es-MX', { hour: 'numeric', minute: '2-digit' });
  }
}

function minutos(hhmm: string): number | null {
  const m = /^(\d{1,2}):(\d{2})/.exec(hhmm ?? '');
  return m ? Number(m[1]) * 60 + Number(m[2]) : null;
}
