import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { PanelLateral } from '../../shared/panel-lateral/panel-lateral';
import { ConsolaIcono } from '../consola/nucleo/consola-icono';
import { mensajeDe } from '../../core/api/api-http.service';
import { UiApiError } from '../../core/api/api.models';
import { AuthService } from '../../core/auth/auth.service';
import { ConfigApi } from '../../core/data/config.api';
import { EmpleadoApi } from '../../core/data/empleado.api';
import { UsuarioApi } from '../../core/data/usuario.api';
import { Area, Empleado } from '../../core/models/empleado.models';
import { Sucursal } from '../../core/models/panel.models';
import {
  Alcance,
  GRUPOS_PERMISOS,
  Permiso,
  PERMISOS_PLANTILLA,
  Plantilla,
  PLANTILLAS,
  REQUIERE,
  textoPlantilla,
} from '../../core/auth/permisos';
import { ContrasenaTemporal, RolPanel, TitularCuenta, UsuarioPanel, UsuarioRequest } from '../../core/models/usuario.models';
import { AvisoService } from '../../core/ui/aviso.service';
import { iniciales } from '../../core/ui/formato';

type EstadoUsuario = 'ACTIVO' | 'CAMBIAR' | 'BLOQUEADO' | 'INACTIVO';

const ESTADO: Record<EstadoUsuario, { texto: string; clase: string }> = {
  ACTIVO: { texto: 'Activo', clase: 'ok' },
  CAMBIAR: { texto: 'Debe cambiar contraseña', clase: 'aviso' },
  BLOQUEADO: { texto: 'Bloqueado', clase: 'error' },
  INACTIVO: { texto: 'Inactivo', clase: 'neutro' },
};


const HORA = new Intl.DateTimeFormat('es-MX', { hour: '2-digit', minute: '2-digit' });
const FECHA = new Intl.DateTimeFormat('es-MX', { day: '2-digit', month: '2-digit', year: 'numeric' });
const FECHA_HORA = new Intl.DateTimeFormat('es-MX', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' });

interface FilaUsuario {
  u: UsuarioPanel;
  ini: string;
  nombre: string;
  rolTexto: string;
  alcance: string;
  sinAreas: boolean;
  estado: EstadoUsuario;
  estadoTexto: string;
  estadoClase: string;
  estadoNota: string;
  acceso: string;
}

function mismoDia(a: Date, b: Date): boolean {
  return a.getFullYear() === b.getFullYear() && a.getMonth() === b.getMonth() && a.getDate() === b.getDate();
}

/** "Hoy 10:41", "Ayer 18:02", "31/10/2026", "Nunca". */
function cuando(iso: string | null): string {
  if (!iso) {
    return 'Nunca';
  }
  const f = new Date(iso);
  const hoy = new Date();
  const ayer = new Date();
  ayer.setDate(hoy.getDate() - 1);
  if (mismoDia(f, hoy)) {
    return `Hoy ${HORA.format(f)}`;
  }
  if (mismoDia(f, ayer)) {
    return `Ayer ${HORA.format(f)}`;
  }
  return FECHA.format(f);
}

function plural(n: number, uno: string, varios: string): string {
  return `${n} ${n === 1 ? uno : varios}`;
}

@Component({
  selector: 'app-usuarios',
  imports: [ReactiveFormsModule, PanelLateral, ConsolaIcono],
  templateUrl: './usuarios.html',
  styleUrl: './usuarios.scss',
})
export class UsuariosPagina implements OnInit {
  private readonly api = inject(UsuarioApi);
  private readonly configApi = inject(ConfigApi);
  private readonly empleadoApi = inject(EmpleadoApi);
  private readonly avisos = inject(AvisoService);
  protected readonly auth = inject(AuthService);

  protected readonly usuarios = signal<UsuarioPanel[]>([]);
  private readonly empleados = signal<Empleado[]>([]);
  private readonly areas = signal<Area[]>([]);
  protected readonly sucursalesCat = signal<Sucursal[]>([]);
  private readonly plantillasServidor = signal<Record<string, Permiso[]>>(PERMISOS_PLANTILLA);
  protected readonly cargando = signal(true);
  protected readonly busqueda = signal('');
  protected readonly filtroRol = signal<RolPanel | 'TODOS'>('TODOS');
  protected readonly panelAbierto = signal(false);

  // ---------- Titular de la cuenta ----------
  protected readonly titular = signal<TitularCuenta | null>(null);
  protected readonly soyTitular = computed(() => this.titular()?.soyTitular === true);
  /** Hay titular y no soy yo: no puedo desactivar ni quitar el rol a administradores. */
  protected readonly limitadoPorTitular = computed(() => !!this.titular()?.titularId && !this.soyTitular());
  protected readonly candidatosTitular = computed(() =>
    this.usuarios().filter((u) => u.rol === 'ADMIN_RH' && u.activo && !u.titular),
  );
  protected readonly transferirAbierto = signal(false);
  protected readonly transferirA = signal(0);
  protected readonly transferirPassword = signal('');
  protected readonly transferirError = signal('');
  protected readonly respondiendo = signal(false);

  protected readonly conteos = computed(() => {
    const l = this.usuarios();
    return { todos: l.length, rh: l.filter((u) => u.rol === 'ADMIN_RH').length, conPermisos: l.filter((u) => u.rol === 'JEFE_AREA').length };
  });
  /** Momento de la última carga: decide si un bloqueo sigue vigente. */
  private readonly ahora = signal(Date.now());

  protected readonly filas = computed<FilaUsuario[]>(() => {
    const q = this.busqueda().trim().toLowerCase();
    const ahora = this.ahora();
    return this.usuarios()
      .filter((u) => this.filtroRol() === 'TODOS' || u.rol === this.filtroRol())
      .filter((u) => !q || u.correo.includes(q) || (u.empleado ?? '').toLowerCase().includes(q))
      .sort((a, b) => Number(b.esYo) - Number(a.esYo) || Number(b.activo) - Number(a.activo) || (a.empleado ?? a.correo).localeCompare(b.empleado ?? b.correo, 'es'))
      .map((u) => {
        const bloqueado = u.activo && !!u.bloqueadoHasta && new Date(u.bloqueadoHasta).getTime() > ahora;
        const estado: EstadoUsuario = !u.activo ? 'INACTIVO' : bloqueado ? 'BLOQUEADO' : u.debeCambiarPassword ? 'CAMBIAR' : 'ACTIVO';
        const sinActivar = estado === 'CAMBIAR' && !u.ultimoAcceso;
        let estadoNota = '';
        if (estado === 'BLOQUEADO') {
          estadoNota = `Intentos fallidos · hasta las ${HORA.format(new Date(u.bloqueadoHasta!))}`;
        } else if (estado === 'CAMBIAR') {
          estadoNota = u.ultimoAcceso ? 'Contraseña restablecida' : `Creado ${cuando(u.creadoEn).toLowerCase()}`;
        } else if (estado === 'INACTIVO') {
          estadoNota = `Desde ${FECHA.format(new Date(u.actualizadoEn))}`;
        }
        let alcance: string;
        let sinAreas = false;
        if (u.rol === 'ADMIN_RH') {
          alcance = u.esYo ? 'Tú · todo el panel' : 'Todo el panel';
        } else if (u.alcance === 'TODO') {
          alcance = `Toda la empresa · ${plural(u.personas, 'persona', 'personas')}`;
        } else if (u.alcance === 'SUCURSALES') {
          alcance = `${u.sucursalesNombres.join(', ')} · ${plural(u.personas, 'persona', 'personas')}`;
        } else if (u.areas.length === 0) {
          alcance = 'No es jefe de ningún área';
          sinAreas = true;
        } else {
          alcance = `${u.areas.join(', ')} · ${plural(u.personas, 'persona', 'personas')}`;
        }
        const nombre = u.empleado ?? u.correo;
        return {
          u,
          ini: iniciales(nombre),
          nombre,
          rolTexto: u.rol === 'ADMIN_RH' ? 'Administrador' : textoPlantilla(u.plantilla),
          alcance,
          sinAreas,
          estado,
          estadoTexto: sinActivar ? 'Sin activar' : ESTADO[estado].texto,
          estadoClase: ESTADO[estado].clase,
          estadoNota,
          acceso: cuando(u.ultimoAcceso),
        };
      });
  });

  protected readonly yo = computed(() => this.usuarios().find((u) => u.esYo) ?? null);

  // ---------- Formulario (alta / edición) ----------
  /** null = nuevo usuario. */
  protected readonly editando = signal<UsuarioPanel | null>(null);
  protected readonly guardando = signal(false);
  protected readonly ocupado = signal(false);
  protected readonly errorForm = signal<string | null>(null);
  protected readonly erroresCampo = signal<Record<string, string>>({});
  protected readonly temporal = signal<ContrasenaTemporal | null>(null);

  protected readonly form = inject(FormBuilder).nonNullable.group({
    rol: ['JEFE_AREA' as RolPanel, Validators.required],
    empleadoId: [0],
    correo: ['', [Validators.required, Validators.email, Validators.maxLength(160)]],
  });

  private readonly valores = signal(this.form.getRawValue());

  /** Empleados que se pueden ligar: activos y sin cuenta (o el que ya tiene este usuario). */
  protected readonly empleadosLibres = computed(() => {
    const actual = this.editando();
    const ocupados = new Set(
      this.usuarios()
        .filter((u) => u.empleadoId !== null && u.usuarioId !== actual?.usuarioId)
        .map((u) => u.empleadoId),
    );
    return this.empleados()
      .filter((e) => e.activo && !ocupados.has(e.empleadoId))
      .sort((a, b) => a.nombreCompleto.localeCompare(b.nombreCompleto));
  });

  /** "Es jefe de: Ventas (5 personas)" para el empleado elegido. */
  protected readonly jefaturaElegida = computed(() => {
    const id = Number(this.valores().empleadoId);
    if (!id) {
      return null;
    }
    const suyas = this.areas().filter((a) => a.activo && a.jefeEmpleadoId === id);
    if (suyas.length === 0) {
      return { ok: false, texto: 'No es jefe de ningún área: asígnalo como jefe en Configuración → Áreas.' };
    }
    const ids = new Set(suyas.map((a) => a.areaId));
    const personas = this.empleados().filter((e) => e.activo && e.areaId !== null && ids.has(e.areaId) && e.empleadoId !== id).length;
    return { ok: true, texto: `Es jefe de: ${suyas.map((a) => a.nombre).join(', ')} (${plural(personas, 'persona', 'personas')})` };
  });

  protected readonly rolElegido = computed(() => this.valores().rol);

  // ---------- Permisos y alcance (usuario con permisos) ----------
  protected readonly grupos = GRUPOS_PERMISOS;
  protected readonly plantillasLista = PLANTILLAS;
  protected readonly plantilla = signal<Plantilla>('JEFE_AREA');
  protected readonly permisos = signal<Set<Permiso>>(new Set(PERMISOS_PLANTILLA.JEFE_AREA));
  protected readonly alcance = signal<Alcance>('AREAS');
  protected readonly sucursalesElegidas = signal<Set<number>>(new Set());
  /** La plantilla con la que abrió el panel: si cambia permisos sueltos se avisa que queda personalizado. */
  protected readonly personalizado = computed(() => this.plantilla() === 'PERSONALIZADO');

  protected readonly gruposVista = computed(() =>
    this.grupos.map((g) => ({
      ...g,
      activos: g.permisos.filter((p) => this.permisos().has(p.id)).length,
    })),
  );

  /** Cuántas personas verá con el alcance elegido (sin contarse a sí mismo). */
  protected readonly personasVera = computed(() => {
    const yo = Number(this.valores().empleadoId) || null;
    const activos = this.empleados().filter((e) => e.activo && e.empleadoId !== yo);
    switch (this.alcance()) {
      case 'TODO':
        return activos.length;
      case 'SUCURSALES':
        return activos.filter((e) => this.sucursalesElegidas().has(e.sucursalId)).length;
      default: {
        if (!yo) {
          return 0;
        }
        const ids = new Set(this.areas().filter((a) => a.activo && a.jefeEmpleadoId === yo).map((a) => a.areaId));
        return activos.filter((e) => (e.areaId !== null && ids.has(e.areaId)) || e.jefeId === yo).length;
      }
    }
  });

  protected tienePermiso(p: Permiso): boolean {
    return this.permisos().has(p);
  }

  protected elegirPlantilla(p: Plantilla): void {
    this.plantilla.set(p);
    if (p !== 'PERSONALIZADO') {
      this.permisos.set(new Set(this.plantillasServidor()[p] ?? PERMISOS_PLANTILLA[p]));
    }
  }

  /** Prende o apaga un permiso; arrastra lo que necesita (o lo que dependía de él) y recalcula la plantilla. */
  protected alternarPermiso(p: Permiso): void {
    const s = new Set(this.permisos());
    if (s.has(p)) {
      s.delete(p);
      for (const [hijo, padre] of Object.entries(REQUIERE)) {
        if (padre === p) {
          s.delete(hijo as Permiso);
        }
      }
    } else {
      s.add(p);
      const padre = REQUIERE[p];
      if (padre) {
        s.add(padre);
      }
    }
    this.permisos.set(s);
    this.plantilla.set(this.plantillaDe(s));
  }

  protected requiereDe(p: Permiso): string {
    const padre = REQUIERE[p];
    if (!padre) {
      return '';
    }
    const t = this.grupos.flatMap((g) => g.permisos).find((x) => x.id === padre);
    return t ? `Incluye “${t.texto.toLowerCase()}”.` : '';
  }

  protected elegirAlcance(a: Alcance): void {
    this.alcance.set(a);
  }

  protected alternarSucursal(id: number): void {
    const s = new Set(this.sucursalesElegidas());
    if (s.has(id)) {
      s.delete(id);
    } else {
      s.add(id);
    }
    this.sucursalesElegidas.set(s);
  }

  protected sucursalElegida(id: number): boolean {
    return this.sucursalesElegidas().has(id);
  }

  private plantillaDe(s: Set<Permiso>): Plantilla {
    for (const [nombre, lista] of Object.entries(this.plantillasServidor())) {
      if (lista.length === s.size && lista.every((x) => s.has(x))) {
        return nombre as Plantilla;
      }
    }
    return 'PERSONALIZADO';
  }

  private cargarPermisos(u: UsuarioPanel | null): void {
    if (!u || u.rol === 'ADMIN_RH') {
      this.plantilla.set('JEFE_AREA');
      this.permisos.set(new Set(this.plantillasServidor()['JEFE_AREA'] ?? PERMISOS_PLANTILLA.JEFE_AREA));
      this.alcance.set('AREAS');
      this.sucursalesElegidas.set(new Set());
      return;
    }
    this.permisos.set(new Set(u.permisos));
    this.plantilla.set(u.plantilla && u.plantilla !== 'ADMINISTRADOR' ? u.plantilla : this.plantillaDe(new Set(u.permisos)));
    this.alcance.set(u.alcance ?? 'AREAS');
    this.sucursalesElegidas.set(new Set(u.sucursales ?? []));
  }

  ngOnInit(): void {
    this.form.valueChanges.subscribe(() => this.valores.set(this.form.getRawValue()));
    void this.cargar();
    void Promise.allSettled([
      this.empleadoApi.buscar(undefined, null),
      this.configApi.areas(),
      this.configApi.sucursales(),
      this.api.plantillas(),
    ]).then(([e, a, s, p]) => {
      if (e.status === 'fulfilled') this.empleados.set(e.value);
      if (a.status === 'fulfilled') this.areas.set(a.value);
      if (s.status === 'fulfilled') this.sucursalesCat.set(s.value.filter((x) => x.activo));
      if (p.status === 'fulfilled') this.plantillasServidor.set(p.value);
    });
  }

  private async cargar(): Promise<void> {
    this.cargando.set(true);
    try {
      const [lista, titular] = await Promise.all([this.api.listar(), this.api.titular()]);
      this.usuarios.set(lista);
      this.titular.set(titular);
      this.ahora.set(Date.now());
    } catch (err) {
      this.avisos.error(err);
    } finally {
      this.cargando.set(false);
    }
  }

  protected leerValor(e: Event): string {
    return (e.target as HTMLInputElement).value;
  }

  protected fechaHora(iso: string | null): string {
    return iso ? FECHA_HORA.format(new Date(iso)) : '—';
  }

  // ---------- Alta y edición ----------

  protected nuevo(): void {
    this.editando.set(null);
    this.form.reset({ rol: 'JEFE_AREA', empleadoId: 0, correo: '' });
    this.cargarPermisos(null);
    this.limpiarErrores();
    this.panelAbierto.set(true);
  }

  protected editar(u: UsuarioPanel): void {
    this.editando.set(u);
    this.form.reset({ rol: u.rol, empleadoId: u.empleadoId ?? 0, correo: u.correo });
    this.cargarPermisos(u);
    this.limpiarErrores();
    this.panelAbierto.set(true);
  }

  protected cerrarPanel(): void {
    this.panelAbierto.set(false);
  }

  /** El titular solo lo edita él mismo; los administradores, solo el titular les cambia el rol. */
  protected readonly bloqueadoPorTitular = computed(() => {
    const u = this.editando();
    return !!u && u.titular && !u.esYo;
  });
  protected readonly rolBloqueado = computed(() => {
    const u = this.editando();
    return !!u && (u.esYo || (u.rol === 'ADMIN_RH' && this.limitadoPorTitular()));
  });

  protected elegirRol(rol: RolPanel): void {
    if (this.rolBloqueado()) {
      return;
    }
    this.form.controls.rol.setValue(rol);
  }

  /** Al elegir empleado, si el correo está vacío se propone el que tiene en su ficha. */
  protected alElegirEmpleado(): void {
    const id = Number(this.form.controls.empleadoId.value);
    const e = this.empleados().find((x) => x.empleadoId === id);
    if (e?.correo && !this.form.controls.correo.value.trim()) {
      this.form.controls.correo.setValue(e.correo);
    }
  }

  protected invalido(campo: 'correo' | 'empleadoId'): boolean {
    if (campo === 'empleadoId') {
      return (this.form.controls.empleadoId.touched && this.rolElegido() === 'JEFE_AREA' && this.alcance() === 'AREAS'
        && !Number(this.valores().empleadoId))
        || !!this.erroresCampo()['empleadoId'];
    }
    const c = this.form.controls.correo;
    return (c.invalid && c.touched) || !!this.erroresCampo()['correo'];
  }

  protected async guardar(): Promise<void> {
    const v = this.form.getRawValue();
    const empleadoId = Number(v.empleadoId) || null;
    const conPermisos = v.rol === 'JEFE_AREA';
    if (this.form.invalid || (conPermisos && this.alcance() === 'AREAS' && !empleadoId)) {
      this.form.markAllAsTouched();
      return;
    }
    if (conPermisos && this.permisos().size === 0) {
      this.errorForm.set('Elige al menos un permiso.');
      return;
    }
    if (conPermisos && this.alcance() === 'SUCURSALES' && this.sucursalesElegidas().size === 0) {
      this.errorForm.set('Elige al menos una sucursal.');
      return;
    }
    const actual = this.editando();
    if (actual && actual.rol === 'ADMIN_RH' && v.rol === 'JEFE_AREA'
      && !confirm(`¿Quitarle a ${actual.correo} el acceso completo? Quedará solo con los permisos que elegiste y tendrá que volver a entrar.`)) {
      return;
    }
    this.guardando.set(true);
    this.limpiarErrores();
    const body: UsuarioRequest = { correo: v.correo.trim().toLowerCase(), rol: v.rol, empleadoId };
    if (conPermisos) {
      body.plantilla = this.plantilla();
      body.permisos = [...this.permisos()];
      body.alcance = this.alcance();
      body.sucursales = this.alcance() === 'SUCURSALES' ? [...this.sucursalesElegidas()] : [];
    }
    try {
      if (actual) {
        const r = await this.api.actualizar(actual.usuarioId, body);
        this.reemplazar(r.data!);
        this.editando.set(r.data!);
        this.panelAbierto.set(false);
        this.avisos.ok(mensajeDe(r, 'Usuario actualizado.'));
      } else {
        const r = await this.api.crear(body);
        this.usuarios.update((l) => [...l, r.data!.usuario]);
        this.editando.set(r.data!.usuario);
        this.panelAbierto.set(false);
        this.temporal.set(r.data!);
        this.avisos.ok(mensajeDe(r, 'Usuario creado.'));
      }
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

  // ---------- Acciones sobre un usuario ----------

  protected async restablecer(u: UsuarioPanel): Promise<void> {
    if (!confirm(`¿Restablecer la contraseña de ${u.correo}? Se generará una temporal y se cerrarán sus sesiones abiertas.`)) {
      return;
    }
    await this.accion(async () => {
      const r = await this.api.restablecer(u.usuarioId);
      this.reemplazar(r.data!.usuario);
      this.panelAbierto.set(false);
      this.temporal.set(r.data!);
      this.avisos.ok(mensajeDe(r, 'Contraseña restablecida.'));
    });
  }

  protected async desbloquear(u: UsuarioPanel): Promise<void> {
    await this.accion(async () => {
      const r = await this.api.desbloquear(u.usuarioId);
      this.reemplazar(r.data!);
      this.avisos.ok(mensajeDe(r, 'Usuario desbloqueado.'));
    });
  }

  protected async cambiarEstado(u: UsuarioPanel): Promise<void> {
    const activar = !u.activo;
    if (!activar && !confirm(`¿Desactivar a ${u.correo}? Ya no podrá entrar al panel y sus sesiones abiertas se cerrarán.`)) {
      return;
    }
    await this.accion(async () => {
      const r = await this.api.estado(u.usuarioId, activar);
      this.reemplazar(r.data!);
      this.avisos.ok(mensajeDe(r, activar ? 'Usuario reactivado.' : 'Usuario desactivado.'));
    });
  }

  /** Acción rápida del renglón (solo bloqueado o inactivo; si no, el renglón abre el panel). */
  protected accionRapida(f: FilaUsuario, ev: Event): void {
    ev.stopPropagation();
    if (f.estado === 'BLOQUEADO') {
      void this.desbloquear(f.u);
    } else if (f.estado === 'INACTIVO') {
      void this.cambiarEstado(f.u);
    }
  }

  // ---------- Titular de la cuenta ----------

  protected abrirTransferir(): void {
    const c = this.candidatosTitular();
    this.transferirA.set(c.length === 1 ? c[0].usuarioId : 0);
    this.transferirPassword.set('');
    this.transferirError.set('');
    this.transferirAbierto.set(true);
  }

  protected async transferir(): Promise<void> {
    if (!this.transferirA()) {
      this.transferirError.set('Elige al administrador que será el titular.');
      return;
    }
    if (!this.transferirPassword()) {
      this.transferirError.set('Escribe tu contraseña para confirmar.');
      return;
    }
    this.transferirError.set('');
    await this.accion(async () => {
      try {
        const r = await this.api.transferirTitular(this.transferirA(), this.transferirPassword());
        this.titular.set(r.data!);
        this.transferirAbierto.set(false);
        this.avisos.ok(mensajeDe(r, 'Solicitud enviada.'));
        await this.cargar();
      } catch (err) {
        this.transferirError.set(err instanceof UiApiError ? err.message : 'No se pudo enviar la solicitud.');
      } finally {
        this.transferirPassword.set('');
      }
    });
  }

  protected async cancelarTransferencia(): Promise<void> {
    await this.accion(async () => {
      const r = await this.api.cancelarTransferencia();
      this.titular.set(r.data!);
      this.avisos.ok(mensajeDe(r, 'Transferencia cancelada.'));
      await this.cargar();
    });
  }

  protected async responderTitular(acepta: boolean): Promise<void> {
    if (acepta && !confirm('¿Aceptas ser el titular de la cuenta? Responderás por ella: plan, facturación y datos de la empresa.')) {
      return;
    }
    this.respondiendo.set(true);
    try {
      const r = await this.api.responderTitular(acepta);
      this.titular.set(r.data!);
      this.avisos.ok(mensajeDe(r, acepta ? 'Ahora eres el titular.' : 'Rechazaste la titularidad.'));
      await this.cargar();
    } catch (err) {
      this.avisos.error(err);
    } finally {
      this.respondiendo.set(false);
    }
  }

  protected desdeTexto(iso: string | null): string {
    return iso ? FECHA.format(new Date(iso)) : '';
  }

  protected bloqueado(u: UsuarioPanel): boolean {
    return u.activo && !!u.bloqueadoHasta && new Date(u.bloqueadoHasta).getTime() > Date.now();
  }

  // ---------- Contraseña temporal ----------

  protected async copiar(): Promise<void> {
    const t = this.temporal();
    if (!t) {
      return;
    }
    try {
      await navigator.clipboard.writeText(t.contrasenaTemporal);
      this.avisos.ok('Contraseña copiada.');
    } catch {
      this.avisos.info('No se pudo copiar: selecciónala y cópiala a mano.');
    }
  }

  protected cerrarTemporal(): void {
    this.temporal.set(null);
  }

  // ---------- Internos ----------

  private async accion(fn: () => Promise<void>): Promise<void> {
    this.ocupado.set(true);
    try {
      await fn();
    } catch (err) {
      this.avisos.error(err);
    } finally {
      this.ocupado.set(false);
    }
  }

  private reemplazar(u: UsuarioPanel): void {
    this.usuarios.update((l) => l.map((x) => (x.usuarioId === u.usuarioId ? u : x)));
    if (this.editando()?.usuarioId === u.usuarioId) {
      this.editando.set(u);
    }
    this.ahora.set(Date.now());
  }

  private limpiarErrores(): void {
    this.errorForm.set(null);
    this.erroresCampo.set({});
  }
}
