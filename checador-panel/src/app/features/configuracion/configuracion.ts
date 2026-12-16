import { FiscalApi } from '../../core/data/fiscal.api';
import { RazonesSociales } from './razones/razones-sociales';
import { PruebaVida } from './prueba-vida/prueba-vida';
import { HorasExtraConfig } from './horas-extra/horas-extra-config';
import { GafetesConfig } from './gafetes/gafetes-config';
import { CuentaConfig } from './cuenta/cuenta-config';
import { ZONA_INICIAL, ZonaChecadoEditor } from './zona-checado/zona-checado';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { mensajeDe } from '../../core/api/api-http.service';
import { UiApiError } from '../../core/api/api.models';
import { ConfigApi } from '../../core/data/config.api';
import { EmpleadoApi } from '../../core/data/empleado.api';
import { Acuerdo, Empresa, ZONAS_MX } from '../../core/models/config.models';
import { Area, Empleado, Puesto } from '../../core/models/empleado.models';
import { TipoIncidencia } from '../../core/models/jornada.models';
import { Dispositivo, FirmaEstado, Sucursal, ZonaChecado } from '../../core/models/panel.models';
import { AvisoService } from '../../core/ui/aviso.service';
import { fechaIso, hoyIso } from '../../core/ui/formato';
import { PanelLateral } from '../../shared/panel-lateral/panel-lateral';
import { ConsolaIcono } from '../consola/nucleo/consola-icono';
import { AvisoPrivacidadComponent } from './aviso-privacidad/aviso-privacidad';

type TipoCatalogo = 'SUCURSAL' | 'AREA' | 'PUESTO';

interface ItemCatalogo {
  id: number;
  nombre: string;
  detalle: string;
  activo: boolean;
}

type Seccion = 'EMPRESA' | 'CUENTA' | 'FISCAL' | 'CATALOGOS' | 'INCIDENCIAS' | 'EXTRA' | 'GAFETE' | 'VIDA' | 'ACUERDO' | 'AVISO' | 'RECALCULO';

const SECCIONES: { id: Seccion; texto: string; icono: string }[] = [
  { id: 'EMPRESA', texto: 'Datos de la empresa', icono: 'empresas' },
  { id: 'CUENTA', texto: 'Plan e inicio de operación', icono: 'calendario' },
  { id: 'FISCAL', texto: 'Razones sociales e IMSS', icono: 'contadores' },
  { id: 'CATALOGOS', texto: 'Sucursales, áreas y puestos', icono: 'equipo' },
  { id: 'INCIDENCIAS', texto: 'Tipos de incidencia', icono: 'calendario' },
  { id: 'EXTRA', texto: 'Horas extra', icono: 'reloj' },
  { id: 'GAFETE', texto: 'Gafete con QR', icono: 'gafete' },
  { id: 'VIDA', texto: 'Prueba de vida', icono: 'escudo' },
  { id: 'ACUERDO', texto: 'Acuerdo de registro', icono: 'reporte' },
  { id: 'AVISO', texto: 'Aviso de privacidad', icono: 'escudo' },
  { id: 'RECALCULO', texto: 'Recalcular jornadas', icono: 'recargar' },
];

/** Color de cada tipo (el mismo de Incidencias). */
export function tonoTipoIncidencia(t: { nombre: string; clave: string; descuentaVacaciones?: boolean }): 'vac' | 'inc' | 'per' | 'fj' {
  const n = `${t.nombre} ${t.clave}`.toLowerCase();
  if (t.descuentaVacaciones || n.includes('vacac')) {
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

interface Catalogo {
  tipo: TipoCatalogo;
  titulo: string;
  placeholder: string;
  items: ItemCatalogo[];
  activos: number;
}

interface EdicionCatalogo {
  tipo: TipoCatalogo;
  /** null = alta. */
  id: number | null;
  activo: boolean;
}

const TITULO_CAT: Record<TipoCatalogo, string> = { SUCURSAL: 'sucursal', AREA: 'área', PUESTO: 'puesto' };
const FECHA = new Intl.DateTimeFormat('es-MX', { day: '2-digit', month: '2-digit', year: 'numeric' });

function plural(n: number, uno: string, varios: string): string {
  return `${n} ${n === 1 ? uno : varios}`;
}

function fechaMx(iso: string): string {
  const [a, m, d] = iso.slice(0, 10).split('-').map(Number);
  return FECHA.format(new Date(a, m - 1, d));
}

@Component({
  selector: 'app-configuracion',
  imports: [ReactiveFormsModule, PanelLateral, ConsolaIcono, AvisoPrivacidadComponent, RazonesSociales, PruebaVida, ZonaChecadoEditor, HorasExtraConfig, GafetesConfig, CuentaConfig],
  templateUrl: './configuracion.html',
  styleUrl: './configuracion.scss',
})
export class ConfiguracionPagina implements OnInit {
  private readonly api = inject(ConfigApi);
  private readonly empleadoApi = inject(EmpleadoApi);
  private readonly avisos = inject(AvisoService);
  private readonly fb = inject(FormBuilder).nonNullable;

  protected readonly ZONAS = ZONAS_MX;

  // ---------- Secciones ----------
  private readonly route = inject(ActivatedRoute);
  protected readonly seccion = signal<Seccion>('EMPRESA');
  protected readonly SECCIONES = SECCIONES;

  protected readonly menuSecciones = computed(() =>
    SECCIONES.map((x) => {
      let marca: { texto: string; tono: 'aviso' | 'neutro' | 'ok' } | null = null;
      if (x.id === 'INCIDENCIAS') {
        marca = { texto: String(this.tipos().filter((t) => t.activo).length), tono: 'neutro' };
      } else if (x.id === 'ACUERDO') {
        if (!this.vigente()) {
          marca = { texto: '!', tono: 'aviso' };
        } else if (this.faltan().length > 0) {
          marca = { texto: String(this.faltan().length), tono: 'aviso' };
        } else if (this.firmas().length > 0) {
          marca = { texto: '✓', tono: 'ok' };
        }
      }
      return { ...x, marca };
    }),
  );

  protected readonly pctFirmas = computed(() => {
    const total = this.firmas().length;
    return total ? Math.round((this.firmaron() / total) * 100) : 0;
  });

  protected elegirSeccion(s: Seccion): void {
    this.seccion.set(s);
  }

  protected leerSeccion(e: Event): Seccion {
    return (e.target as HTMLSelectElement).value as Seccion;
  }

  // ---------- Datos de la empresa ----------
  protected readonly empresa = signal<Empresa | null>(null);
  protected readonly guardandoEmpresa = signal(false);
  protected readonly errorEmpresa = signal<string | null>(null);
  protected readonly erroresEmpresa = signal<Record<string, string>>({});
  protected readonly formEmpresa = this.fb.group({
    razonSocial: ['', [Validators.required, Validators.maxLength(200)]],
    nombreComercial: ['', Validators.maxLength(200)],
    rfc: ['', Validators.pattern(/^([A-ZÑ&]{3,4}[0-9]{6}[A-Z0-9]{3})?$/)],
    zonaHoraria: ['America/Mexico_City', Validators.required],
    avisoPrivacidadUrl: ['', [Validators.maxLength(500), Validators.pattern(/^(https?:\/\/\S+)?$/)]],
  });
  /** La zona guardada no está en la lista de México: se agrega como opción para no perderla. */
  protected readonly zonaFueraDeLista = computed(() => {
    const z = this.empresa()?.zonaHoraria;
    return z && !ZONAS_MX.some((x) => x.id === z) ? z : null;
  });

  // ---------- Datos ----------
  protected readonly sucursales = signal<Sucursal[]>([]);
  protected readonly areas = signal<Area[]>([]);
  protected readonly puestos = signal<Puesto[]>([]);
  protected readonly empleados = signal<Empleado[]>([]);
  protected readonly dispositivos = signal<Dispositivo[]>([]);
  protected readonly tipos = signal<TipoIncidencia[]>([]);
  protected readonly acuerdos = signal<Acuerdo[]>([]);
  protected readonly firmas = signal<FirmaEstado[]>([]);
  protected readonly cargando = signal(true);

  private readonly activos = computed(() => this.empleados().filter((e) => e.activo));
  protected readonly jefesPosibles = computed(() =>
    [...this.activos()].sort((a, b) => a.nombreCompleto.localeCompare(b.nombreCompleto)),
  );

  protected readonly catalogos = computed<Catalogo[]>(() => {
    const emp = this.activos();
    const nombres = new Map(this.empleados().map((e) => [e.empleadoId, e.nombreCompleto]));
    const zona = (z: string | null) => ZONAS_MX.find((x) => x.id === z)?.id ?? z ?? 'zona de la empresa';
    const orden = <T extends { activo: boolean; nombre: string }>(l: T[]) =>
      [...l].sort((a, b) => Number(b.activo) - Number(a.activo) || a.nombre.localeCompare(b.nombre));

    const sucursales = orden(this.sucursales()).map((s) => {
      const nEmp = emp.filter((e) => e.sucursalId === s.sucursalId).length;
      const nTab = this.dispositivos().filter((d) => d.sucursalId === s.sucursalId && d.activo).length;
      return {
        id: s.sucursalId,
        nombre: s.nombre,
        activo: s.activo,
        detalle: s.activo
          ? `${zona(s.zonaHoraria)} · ${plural(nEmp, 'empleado', 'empleados')} · ${plural(nTab, 'tablet', 'tablets')}` +
            (s.zona && s.zona.modo !== 'APAGADA' ? ` · zona de ${s.zona.radioM} m` : '')
          : 'Inactiva',
      };
    });
    const areas = orden(this.areas()).map((a) => ({
      id: a.areaId,
      nombre: a.nombre,
      activo: a.activo,
      detalle: !a.activo
        ? 'Inactiva'
        : `${a.jefeEmpleadoId ? 'Jefe: ' + (nombres.get(a.jefeEmpleadoId) ?? '—') : 'Sin jefe asignado'} · ${plural(
            emp.filter((e) => e.areaId === a.areaId).length,
            'persona',
            'personas',
          )}`,
    }));
    const puestos = orden(this.puestos()).map((p) => ({
      id: p.puestoId,
      nombre: p.nombre,
      activo: p.activo,
      detalle: p.activo ? plural(emp.filter((e) => e.puestoId === p.puestoId).length, 'empleado', 'empleados') : 'Inactivo',
    }));
    return [
      { tipo: 'SUCURSAL', titulo: 'Sucursales', placeholder: 'Nueva sucursal', items: sucursales, activos: sucursales.filter((x) => x.activo).length },
      { tipo: 'AREA', titulo: 'Áreas', placeholder: 'Nueva área', items: areas, activos: areas.filter((x) => x.activo).length },
      { tipo: 'PUESTO', titulo: 'Puestos', placeholder: 'Nuevo puesto', items: puestos, activos: puestos.filter((x) => x.activo).length },
    ];
  });

  protected readonly tonoTipo = tonoTipoIncidencia;

  protected readonly tiposOrdenados = computed(() =>
    [...this.tipos()].sort((a, b) => Number(b.activo) - Number(a.activo) || a.nombre.localeCompare(b.nombre)),
  );

  protected readonly vigente = computed(() => this.acuerdos().find((a) => a.vigente) ?? null);
  protected readonly anteriores = computed(() =>
    this.acuerdos()
      .filter((a) => !a.vigente)
      .sort((a, b) => b.vigenteDesde.localeCompare(a.vigenteDesde)),
  );
  protected readonly firmaron = computed(() => this.firmas().filter((f) => f.firmado).length);
  protected readonly faltan = computed(() => this.firmas().filter((f) => !f.firmado));
  protected readonly verTexto = signal(false);

  // ---------- Alta rápida (un campo por catálogo) ----------
  protected readonly nuevoNombre = signal<Record<TipoCatalogo, string>>({ SUCURSAL: '', AREA: '', PUESTO: '' });
  protected readonly agregando = signal<TipoCatalogo | null>(null);

  // ---------- Edición de catálogo ----------
  protected readonly panelCat = signal(false);
  protected readonly edicion = signal<EdicionCatalogo | null>(null);
  protected readonly tituloModalCat = computed(() => {
    const e = this.edicion();
    return e ? `${e.id ? 'Editar' : 'Nueva'} ${TITULO_CAT[e.tipo]}`.replace('Nueva puesto', 'Nuevo puesto') : '';
  });
  protected readonly guardandoCat = signal(false);
  protected readonly errorCat = signal<string | null>(null);
  private readonly fiscalApi = inject(FiscalApi);
  protected readonly formCat = this.fb.group({
    nombre: ['', [Validators.required, Validators.maxLength(120)]],
    direccion: ['', Validators.maxLength(300)],
    zonaHoraria: [''],
    jefeEmpleadoId: [0],
    registroPatronalId: [0],
  });

  /** Zona de checado de la sucursal que se edita (se guarda junto con la sucursal). */
  protected readonly zonaSucursal = signal<ZonaChecado>(ZONA_INICIAL);
  protected readonly zonaInvalida = signal(false);
  /** Cambia en cada apertura del panel para que el editor de zona tome el valor nuevo. */
  protected readonly aperturaZona = signal(0);

  /** Registros patronales activos, para elegir el de cada sucursal. */
  protected readonly registros = signal<{ id: number; texto: string }[]>([]);

  private async cargarRegistros(): Promise<void> {
    try {
      const l = await this.fiscalApi.listar();
      this.registros.set(
        l.filter((r) => r.activo).flatMap((r) =>
          r.registros.filter((x) => x.activo).map((x) => ({ id: x.registroPatronalId, texto: `${x.clave} · ${r.nombre}` })),
        ),
      );
    } catch {
      this.registros.set([]);
    }
  }

  // ---------- Tipos de incidencia ----------
  protected readonly panelTipo = signal(false);
  protected readonly tipoEditando = signal<TipoIncidencia | null>(null);
  protected readonly guardandoTipo = signal(false);
  protected readonly errorTipo = signal<string | null>(null);
  protected readonly erroresTipo = signal<Record<string, string>>({});
  protected readonly formTipo = this.fb.group({
    clave: ['', [Validators.required, Validators.pattern(/^[A-Z][A-Z0-9_]{1,29}$/)]],
    nombre: ['', [Validators.required, Validators.minLength(3), Validators.maxLength(60)]],
    conGoce: [true],
    descuentaVacaciones: [false],
    requiereFolio: [false],
    activo: [true],
  });

  // ---------- Acuerdo ----------
  protected readonly panelAcuerdo = signal(false);
  protected readonly publicando = signal(false);
  protected readonly errorAcuerdo = signal<string | null>(null);
  protected readonly erroresAcuerdo = signal<Record<string, string>>({});
  protected readonly formAcuerdo = this.fb.group({
    version: ['', [Validators.required, Validators.maxLength(20)]],
    titulo: ['', [Validators.required, Validators.maxLength(160)]],
    vigenteDesde: [hoyIso(), Validators.required],
    texto: ['', [Validators.required, Validators.minLength(50), Validators.maxLength(50000)]],
  });

  // ---------- Recalcular ----------
  protected readonly recalculando = signal(false);
  protected readonly formRecalculo = this.fb.group({
    desde: [this.haceDias(14), Validators.required],
    hasta: [hoyIso(), Validators.required],
  });

  ngOnInit(): void {
    const pedida = (this.route.snapshot.queryParamMap.get('seccion') ?? '').toUpperCase();
    if (SECCIONES.some((x) => x.id === pedida)) {
      this.seccion.set(pedida as Seccion);
    }
    void this.cargar();
  }

  private async cargar(): Promise<void> {
    this.cargando.set(true);
    const [empresa, suc, areas, puestos, emp, disp, tipos, acuerdos] = await Promise.allSettled([
      this.api.empresa(),
      this.api.sucursales(),
      this.api.areas(),
      this.api.puestos(),
      this.empleadoApi.buscar(undefined, null),
      this.api.dispositivos(),
      this.api.tiposIncidencia(),
      this.api.acuerdos(),
    ]);
    if (empresa.status === 'fulfilled') this.ponerEmpresa(empresa.value);
    if (suc.status === 'fulfilled') this.sucursales.set(suc.value);
    if (areas.status === 'fulfilled') this.areas.set(areas.value);
    if (puestos.status === 'fulfilled') this.puestos.set(puestos.value);
    if (emp.status === 'fulfilled') this.empleados.set(emp.value);
    if (disp.status === 'fulfilled') this.dispositivos.set(disp.value);
    if (tipos.status === 'fulfilled') this.tipos.set(tipos.value);
    if (acuerdos.status === 'fulfilled') this.acuerdos.set(acuerdos.value);
    const fallo = [empresa, suc, areas, puestos, tipos, acuerdos].find((r) => r.status === 'rejected');
    if (fallo && fallo.status === 'rejected') {
      this.avisos.error(fallo.reason);
    }
    await this.cargarFirmas();
    this.cargando.set(false);
  }

  private async cargarFirmas(): Promise<void> {
    if (!this.vigente()) {
      this.firmas.set([]);
      return;
    }
    try {
      this.firmas.set(await this.api.firmas());
    } catch {
      this.firmas.set([]);
    }
  }

  // ================= Empresa =================

  private ponerEmpresa(e: Empresa): void {
    this.empresa.set(e);
    this.formEmpresa.reset({
      razonSocial: e.razonSocial,
      nombreComercial: e.nombreComercial ?? '',
      rfc: e.rfc ?? '',
      zonaHoraria: e.zonaHoraria,
      avisoPrivacidadUrl: e.avisoPrivacidadUrl ?? '',
    });
  }

  protected rfcMayusculas(): void {
    const c = this.formEmpresa.controls.rfc;
    const v = c.value.toUpperCase().replace(/\s/g, '');
    if (v !== c.value) {
      c.setValue(v);
    }
  }

  protected empresaInvalida(campo: 'razonSocial' | 'nombreComercial' | 'rfc' | 'zonaHoraria' | 'avisoPrivacidadUrl'): boolean {
    const c = this.formEmpresa.controls[campo];
    return (c.invalid && c.touched) || !!this.erroresEmpresa()[campo];
  }

  protected descartarEmpresa(): void {
    const e = this.empresa();
    if (e) {
      this.ponerEmpresa(e);
    }
    this.errorEmpresa.set(null);
    this.erroresEmpresa.set({});
  }

  protected async guardarEmpresa(): Promise<void> {
    if (this.formEmpresa.invalid) {
      this.formEmpresa.markAllAsTouched();
      return;
    }
    const v = this.formEmpresa.getRawValue();
    const anterior = this.empresa();
    if (anterior && anterior.zonaHoraria !== v.zonaHoraria
      && !confirm('¿Cambiar la zona horaria de la empresa? Aplica a las checadas nuevas de las sucursales que usan la zona de la empresa. Si hay días ya calculados, recalcúlalos abajo.')) {
      return;
    }
    this.guardandoEmpresa.set(true);
    this.errorEmpresa.set(null);
    this.erroresEmpresa.set({});
    try {
      const r = await this.api.guardarEmpresa({
        razonSocial: v.razonSocial.trim(),
        nombreComercial: v.nombreComercial.trim() || null,
        rfc: v.rfc.trim() || null,
        zonaHoraria: v.zonaHoraria,
        avisoPrivacidadUrl: v.avisoPrivacidadUrl.trim() || null,
      });
      this.ponerEmpresa(r.data!);
      this.avisos.ok(mensajeDe(r, 'Datos de la empresa actualizados.'));
    } catch (err) {
      if (err instanceof UiApiError) {
        this.errorEmpresa.set(err.message);
        this.erroresEmpresa.set(err.fieldErrors);
      } else {
        this.avisos.error(err);
      }
    } finally {
      this.guardandoEmpresa.set(false);
    }
  }

  // ================= Catálogos =================

  protected leerValor(e: Event): string {
    return (e.target as HTMLInputElement).value;
  }

  protected escribirNuevo(tipo: TipoCatalogo, valor: string): void {
    this.nuevoNombre.update((m) => ({ ...m, [tipo]: valor }));
  }

  protected async agregar(tipo: TipoCatalogo): Promise<void> {
    const nombre = this.nuevoNombre()[tipo].trim();
    if (!nombre) {
      document.getElementById('nuevo-' + tipo)?.focus();
      return;
    }
    this.agregando.set(tipo);
    try {
      if (tipo === 'SUCURSAL') {
        const r = await this.api.guardarSucursal(null, { nombre, direccion: null, zonaHoraria: null, registroPatronalId: null });
        this.sucursales.update((l) => [...l, r.data!]);
        this.avisos.ok(mensajeDe(r, 'Sucursal registrada.'));
      } else if (tipo === 'AREA') {
        const r = await this.api.guardarArea(null, { nombre, jefeEmpleadoId: null });
        this.areas.update((l) => [...l, r.data!]);
        this.avisos.ok(mensajeDe(r, 'Área registrada.'));
      } else {
        const r = await this.api.guardarPuesto(null, nombre);
        this.puestos.update((l) => [...l, r.data!]);
        this.avisos.ok(mensajeDe(r, 'Puesto registrado.'));
      }
      this.escribirNuevo(tipo, '');
    } catch (err) {
      this.avisos.error(err);
    } finally {
      this.agregando.set(null);
    }
  }

  protected editarCatalogo(tipo: TipoCatalogo, id: number): void {
    this.errorCat.set(null);
    if (tipo === 'SUCURSAL') {
      const s = this.sucursales().find((x) => x.sucursalId === id)!;
      this.formCat.reset({ nombre: s.nombre, direccion: s.direccion ?? '', zonaHoraria: s.zonaHoraria ?? '', jefeEmpleadoId: 0,
        registroPatronalId: s.registroPatronalId ?? 0 });
      this.zonaSucursal.set(s.zona ?? ZONA_INICIAL);
      this.zonaInvalida.set(false);
      this.aperturaZona.update((n) => n + 1);
      void this.cargarRegistros();
      this.edicion.set({ tipo, id, activo: s.activo });
    } else if (tipo === 'AREA') {
      const a = this.areas().find((x) => x.areaId === id)!;
      this.formCat.reset({ nombre: a.nombre, direccion: '', zonaHoraria: '', jefeEmpleadoId: a.jefeEmpleadoId ?? 0 });
      this.edicion.set({ tipo, id, activo: a.activo });
    } else {
      const p = this.puestos().find((x) => x.puestoId === id)!;
      this.formCat.reset({ nombre: p.nombre, direccion: '', zonaHoraria: '', jefeEmpleadoId: 0 });
      this.edicion.set({ tipo, id, activo: p.activo });
    }
    this.panelCat.set(true);
  }

  protected cerrarCatalogo(): void {
    this.panelCat.set(false);
  }

  protected async guardarCatalogo(): Promise<void> {
    const e = this.edicion();
    if (!e) {
      return;
    }
    if (this.formCat.invalid) {
      this.formCat.markAllAsTouched();
      return;
    }
    if (e.tipo === 'SUCURSAL' && this.zonaInvalida()) {
      this.errorCat.set('Revisa la ubicación de la zona de checado.');
      return;
    }
    const v = this.formCat.getRawValue();
    this.guardandoCat.set(true);
    this.errorCat.set(null);
    try {
      if (e.tipo === 'SUCURSAL') {
        const r = await this.api.guardarSucursal(e.id, {
          nombre: v.nombre.trim(),
          direccion: v.direccion.trim() || null,
          zonaHoraria: v.zonaHoraria || null,
          registroPatronalId: Number(v.registroPatronalId) || null,
          zona: this.zonaSucursal(),
        });
        this.sucursales.update((l) => l.map((x) => (x.sucursalId === e.id ? r.data! : x)));
        this.avisos.ok(mensajeDe(r, 'Sucursal actualizada.'));
      } else if (e.tipo === 'AREA') {
        const r = await this.api.guardarArea(e.id, { nombre: v.nombre.trim(), jefeEmpleadoId: Number(v.jefeEmpleadoId) || null });
        this.areas.update((l) => l.map((x) => (x.areaId === e.id ? r.data! : x)));
        this.avisos.ok(mensajeDe(r, 'Área actualizada.'));
      } else {
        const r = await this.api.guardarPuesto(e.id, v.nombre.trim());
        this.puestos.update((l) => l.map((x) => (x.puestoId === e.id ? r.data! : x)));
        this.avisos.ok(mensajeDe(r, 'Puesto actualizado.'));
      }
      this.panelCat.set(false);
    } catch (err) {
      if (err instanceof UiApiError) {
        this.errorCat.set(err.message);
      } else {
        this.avisos.error(err);
      }
    } finally {
      this.guardandoCat.set(false);
    }
  }

  protected async estadoCatalogo(): Promise<void> {
    const e = this.edicion();
    if (!e?.id) {
      return;
    }
    const activar = !e.activo;
    if (!activar && !confirm(`¿Desactivar este registro? Ya no aparecerá para asignarlo; lo que ya lo usa se conserva.`)) {
      return;
    }
    this.guardandoCat.set(true);
    this.errorCat.set(null);
    try {
      if (e.tipo === 'SUCURSAL') {
        const r = await this.api.estadoSucursal(e.id, activar);
        this.sucursales.update((l) => l.map((x) => (x.sucursalId === e.id ? r.data! : x)));
        this.avisos.ok(mensajeDe(r));
      } else if (e.tipo === 'AREA') {
        const r = await this.api.estadoArea(e.id, activar);
        this.areas.update((l) => l.map((x) => (x.areaId === e.id ? r.data! : x)));
        this.avisos.ok(mensajeDe(r));
      } else {
        const r = await this.api.estadoPuesto(e.id, activar);
        this.puestos.update((l) => l.map((x) => (x.puestoId === e.id ? r.data! : x)));
        this.avisos.ok(mensajeDe(r));
      }
      this.panelCat.set(false);
    } catch (err) {
      if (err instanceof UiApiError) {
        this.errorCat.set(err.message);
      } else {
        this.avisos.error(err);
      }
    } finally {
      this.guardandoCat.set(false);
    }
  }

  protected catInvalido(): boolean {
    const c = this.formCat.controls.nombre;
    return c.invalid && c.touched;
  }

  // ================= Tipos de incidencia =================

  protected abrirTipo(t: TipoIncidencia | null): void {
    this.tipoEditando.set(t);
    this.errorTipo.set(null);
    this.erroresTipo.set({});
    this.formTipo.reset(
      t
        ? {
            clave: t.clave,
            nombre: t.nombre,
            conGoce: t.conGoce,
            descuentaVacaciones: t.descuentaVacaciones,
            requiereFolio: t.requiereFolio,
            activo: t.activo,
          }
        : { clave: '', nombre: '', conGoce: true, descuentaVacaciones: false, requiereFolio: false, activo: true },
    );
    if (t) {
      this.formTipo.controls.clave.disable();
    } else {
      this.formTipo.controls.clave.enable();
    }
    this.panelTipo.set(true);
  }

  protected cerrarTipo(): void {
    this.panelTipo.set(false);
  }

  /** La clave se sugiere a partir del nombre mientras es un tipo nuevo. */
  protected sugerirClave(): void {
    if (this.tipoEditando() || this.formTipo.controls.clave.dirty) {
      return;
    }
    const clave = this.formTipo.controls.nombre.value
      .normalize('NFD')
      .replace(/[\u0300-\u036f]/g, '')
      .toUpperCase()
      .replace(/[^A-Z0-9]+/g, '_')
      .replace(/^_+|_+$/g, '')
      .replace(/^[0-9_]+/, '')
      .slice(0, 30);
    this.formTipo.controls.clave.setValue(clave);
  }

  protected claveMayusculas(): void {
    const c = this.formTipo.controls.clave;
    const v = c.value.toUpperCase().replace(/[^A-Z0-9_]/g, '_');
    if (v !== c.value) {
      c.setValue(v);
    }
  }

  protected tipoInvalido(campo: 'clave' | 'nombre'): boolean {
    const c = this.formTipo.controls[campo];
    return (c.invalid && c.touched) || !!this.erroresTipo()[campo];
  }

  protected async guardarTipo(): Promise<void> {
    if (this.formTipo.invalid) {
      this.formTipo.markAllAsTouched();
      return;
    }
    const v = this.formTipo.getRawValue();
    const actual = this.tipoEditando();
    this.guardandoTipo.set(true);
    this.errorTipo.set(null);
    this.erroresTipo.set({});
    try {
      const r = await this.api.guardarTipo(actual?.tipoIncidenciaId ?? null, {
        clave: v.clave.trim(),
        nombre: v.nombre.trim(),
        conGoce: v.conGoce,
        descuentaVacaciones: v.descuentaVacaciones,
        requiereFolio: v.requiereFolio,
        activo: v.activo,
      });
      const t = r.data!;
      this.tipos.update((l) =>
        actual ? l.map((x) => (x.tipoIncidenciaId === t.tipoIncidenciaId ? t : x)) : [...l, t],
      );
      this.avisos.ok(mensajeDe(r, actual ? 'Tipo de incidencia actualizado.' : 'Tipo de incidencia registrado.'));
      this.panelTipo.set(false);
    } catch (err) {
      if (err instanceof UiApiError) {
        this.errorTipo.set(err.message);
        this.erroresTipo.set(err.fieldErrors);
      } else {
        this.avisos.error(err);
      }
    } finally {
      this.guardandoTipo.set(false);
    }
  }

  // ================= Acuerdo =================

  protected fecha(iso: string): string {
    return fechaMx(iso);
  }

  protected huella(hash: string): string {
    return hash.length > 10 ? `${hash.slice(0, 4)}…${hash.slice(-4)}` : hash;
  }

  protected abrirAcuerdo(): void {
    const v = this.vigente();
    this.errorAcuerdo.set(null);
    this.erroresAcuerdo.set({});
    this.formAcuerdo.reset({
      version: v ? this.siguienteVersion(v.version) : '1.0',
      titulo: v?.titulo ?? 'Acuerdo de registro electrónico de la jornada',
      vigenteDesde: hoyIso(),
      texto: v?.texto ?? '',
    });
    this.panelAcuerdo.set(true);
  }

  protected cerrarAcuerdo(): void {
    this.panelAcuerdo.set(false);
  }

  protected acuerdoInvalido(campo: 'version' | 'titulo' | 'vigenteDesde' | 'texto'): boolean {
    const c = this.formAcuerdo.controls[campo];
    return (c.invalid && c.touched) || !!this.erroresAcuerdo()[campo];
  }

  protected largoTexto(): number {
    return this.formAcuerdo.controls.texto.value.length;
  }

  protected async publicarAcuerdo(): Promise<void> {
    if (this.formAcuerdo.invalid) {
      this.formAcuerdo.markAllAsTouched();
      return;
    }
    const v = this.formAcuerdo.getRawValue();
    const actual = this.vigente();
    if (actual && v.texto.trim() === actual.texto.trim() && !confirm('El texto es igual al de la versión vigente. ¿Publicarla de todos modos? Todos tendrán que volver a firmar.')) {
      return;
    }
    if (!confirm(`¿Publicar la versión ${v.version.trim()}? Ya no se podrá editar y todos los empleados tendrán que firmarla en la tablet.`)) {
      return;
    }
    this.publicando.set(true);
    this.errorAcuerdo.set(null);
    this.erroresAcuerdo.set({});
    try {
      const r = await this.api.publicarAcuerdo({
        version: v.version.trim(),
        titulo: v.titulo.trim(),
        texto: v.texto.trim(),
        vigenteDesde: v.vigenteDesde,
      });
      this.avisos.ok(mensajeDe(r, 'Versión del acuerdo publicada.'));
      this.panelAcuerdo.set(false);
      this.acuerdos.set(await this.api.acuerdos());
      await this.cargarFirmas();
    } catch (err) {
      if (err instanceof UiApiError) {
        this.errorAcuerdo.set(err.message);
        this.erroresAcuerdo.set(err.fieldErrors);
      } else {
        this.avisos.error(err);
      }
    } finally {
      this.publicando.set(false);
    }
  }

  /** "1.0" → "1.1"; "2" → "3"; otro formato → igual (RH lo cambia). */
  private siguienteVersion(v: string): string {
    const m = /^(\d+)\.(\d+)$/.exec(v.trim());
    if (m) {
      return `${m[1]}.${Number(m[2]) + 1}`;
    }
    return /^\d+$/.test(v.trim()) ? String(Number(v) + 1) : v;
  }

  // ================= Recalcular =================

  protected async recalcular(): Promise<void> {
    const v = this.formRecalculo.getRawValue();
    if (!v.desde || !v.hasta || v.desde > v.hasta) {
      this.avisos.info('Revisa el rango: la fecha inicial debe ser anterior a la final.');
      return;
    }
    this.recalculando.set(true);
    try {
      const r = await this.api.recalcularJornadas(v.desde, v.hasta);
      this.avisos.ok(mensajeDe(r, `Se recalcularon ${r.data ?? 0} jornadas.`));
    } catch (err) {
      this.avisos.error(err);
    } finally {
      this.recalculando.set(false);
    }
  }

  private haceDias(n: number): string {
    const d = new Date();
    d.setDate(d.getDate() - n);
    return fechaIso(d);
  }
}
