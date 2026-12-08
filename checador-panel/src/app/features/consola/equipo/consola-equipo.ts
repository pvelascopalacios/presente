import { Component, computed, inject, OnInit, signal, viewChild } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { UiApiError } from '../../../core/api/api.models';
import { AvisoService } from '../../../core/ui/aviso.service';
import { Modal } from '../../../shared/modal/modal';
import { ConsolaApi } from '../nucleo/consola.api';
import { ConsolaAuthService } from '../nucleo/consola-auth.service';
import { ConsolaIcono } from '../nucleo/consola-icono';
import { AccesoMiembro, MiembroConsola, ROL_DESCRIPCION, ROL_TEXTO, RolConsola } from '../nucleo/consola.models';
import { fechaHora, haceCuanto } from '../nucleo/formato-consola';

type Pestana = 'ROL' | 'ACCESO';
/** ver: detalle · nuevo: alta · datos: editar nombre y correo. */
type Modo = 'ver' | 'nuevo' | 'datos';

const ROLES: RolConsola[] = ['DUENO', 'COBRANZA', 'SOPORTE', 'VENTAS'];

/** Etiquetas de permisos por rol (misma regla que ConsolaPermisos en la API). */
const PERMISOS_ROL: Record<RolConsola, string[]> = {
  DUENO: ['Ver empresas', 'Alta de empresas', 'Pagos y planes', 'Equipos', 'Suspender', 'Acceso del titular', 'Contadoras', 'Usuarios'],
  COBRANZA: ['Ver empresas', 'Pagos y planes', 'Equipos rentados o propios', 'Suspender'],
  SOPORTE: ['Ver empresas', 'Acceso del titular', 'Contadoras'],
  VENTAS: ['Ver empresas', 'Alta de empresas'],
};

/** Color de cada rol (avatar y etiqueta). */
const TONO_ROL: Record<RolConsola, string> = { DUENO: 'lila', COBRANZA: 'aviso', SOPORTE: 'info', VENTAS: 'ok' };

const MATRIZ: { accion: string; roles: RolConsola[] }[] = [
  { accion: 'Ver empresas', roles: ['DUENO', 'COBRANZA', 'SOPORTE', 'VENTAS'] },
  { accion: 'Dar de alta empresas', roles: ['DUENO', 'VENTAS'] },
  { accion: 'Planes y pagos', roles: ['DUENO', 'COBRANZA'] },
  { accion: 'Equipos rentados o propios', roles: ['DUENO', 'COBRANZA'] },
  { accion: 'Suspender o reactivar', roles: ['DUENO', 'COBRANZA'] },
  { accion: 'Restablecer acceso del titular', roles: ['DUENO', 'SOPORTE'] },
  { accion: 'Contadoras', roles: ['DUENO', 'SOPORTE'] },
  { accion: 'Usuarios de la consola', roles: ['DUENO'] },
];

function iniciales(nombre: string): string {
  const p = nombre.trim().split(/\s+/).filter(Boolean);
  return ((p[0]?.[0] ?? '') + (p.length > 1 ? p[p.length - 1][0] : '')).toUpperCase() || '?';
}

/**
 * Usuarios de la consola y su rol. Solo el Dueño entra aquí. Nadie se desactiva ni se quita el rol de Dueño
 * a sí mismo y siempre queda al menos un Dueño activo (lo valida la API).
 */
@Component({
  selector: 'app-consola-equipo',
  imports: [ReactiveFormsModule, NgTemplateOutlet, Modal, ConsolaIcono],
  templateUrl: './consola-equipo.html',
  styleUrl: './consola-equipo.scss',
})
export class ConsolaEquipo implements OnInit {
  private readonly api = inject(ConsolaApi);
  private readonly auth = inject(ConsolaAuthService);
  private readonly avisos = inject(AvisoService);

  protected readonly fechaHora = fechaHora;
  protected readonly iniciales = iniciales;
  protected readonly ROL_TEXTO = ROL_TEXTO;
  protected readonly ROL_DESCRIPCION = ROL_DESCRIPCION;
  protected readonly PERMISOS_ROL = PERMISOS_ROL;
  protected readonly TONO_ROL = TONO_ROL;
  protected readonly roles = ROLES;
  protected readonly matriz = MATRIZ;

  protected readonly miembros = signal<MiembroConsola[]>([]);
  protected readonly cargando = signal(true);
  protected readonly trabajando = signal(false);
  protected readonly seleccionadoId = signal<number | null>(null);
  protected readonly modo = signal<Modo>('ver');
  protected readonly pestana = signal<Pestana>('ROL');
  protected readonly masAbierto = signal(false);
  protected readonly matrizAbierta = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly acceso = signal<AccesoMiembro | null>(null);
  /** Rol elegido (borrador): en el detalle se aplica con "Cambiar a…"; en el alta va con el formulario. */
  protected readonly rolElegido = signal<RolConsola>('COBRANZA');

  private readonly modalAcceso = viewChild.required<Modal>('modalAcceso');

  protected readonly form = inject(FormBuilder).nonNullable.group({
    nombre: ['', [Validators.required, Validators.minLength(2), Validators.maxLength(120)]],
    correo: ['', [Validators.required, Validators.email]],
  });

  protected readonly yoId = computed(() => this.auth.admin()?.adminId ?? null);

  protected readonly sel = computed(() => {
    const id = this.seleccionadoId();
    return id ? (this.miembros().find((m) => m.adminId === id) ?? null) : null;
  });

  protected readonly esYo = computed(() => this.sel()?.adminId === this.yoId());

  protected readonly resumen = computed(() => {
    const activos = this.miembros().filter((m) => m.activo);
    const partes = ROLES.map((r) => ({ r, n: activos.filter((m) => m.rol === r).length }))
      .filter((x) => x.n > 0)
      .map((x) => `${x.n} ${ROL_TEXTO[x.r]}`);
    const total = this.miembros().length;
    return [`${total} ${total === 1 ? 'usuario' : 'usuarios'}`, ...partes].join(' · ');
  });

  protected readonly cambioRol = computed(() => {
    const m = this.sel();
    return this.modo() === 'ver' && !!m && m.rol !== this.rolElegido();
  });

  protected readonly whatsapp = computed(() => {
    const a = this.acceso();
    if (!a) {
      return '';
    }
    const texto =
      `Hola ${a.miembro.nombre.split(' ')[0]}, ya tienes acceso a la consola de Presente como ${ROL_TEXTO[a.miembro.rol]}.\n\n` +
      `Entra en: ${a.direccion}\nCorreo: ${a.correo}\nContraseña temporal: ${a.contrasenaTemporal}\n\n` +
      'Al entrar te pedirá crear tu propia contraseña.';
    return `https://wa.me/?text=${encodeURIComponent(texto)}`;
  });

  ngOnInit(): void {
    void this.cargar();
  }

  protected async cargar(): Promise<void> {
    this.cargando.set(true);
    try {
      const l = await this.api.equipo();
      this.miembros.set(l);
      const id = this.seleccionadoId();
      const actual = id ? l.find((m) => m.adminId === id) : null;
      if (this.modo() === 'ver') {
        if (actual) {
          this.rolElegido.set(actual.rol);
        } else if (l.length > 0) {
          this.seleccionar(l[0]);
        }
      }
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.cargando.set(false);
    }
  }

  protected seleccionar(m: MiembroConsola): void {
    this.seleccionadoId.set(m.adminId);
    this.modo.set('ver');
    this.pestana.set('ROL');
    this.masAbierto.set(false);
    this.error.set(null);
    this.rolElegido.set(m.rol);
  }

  protected nuevo(): void {
    this.seleccionadoId.set(null);
    this.modo.set('nuevo');
    this.error.set(null);
    this.rolElegido.set('COBRANZA');
    this.form.reset({ nombre: '', correo: '' });
  }

  protected editarDatos(): void {
    const m = this.sel();
    if (!m) {
      return;
    }
    this.masAbierto.set(false);
    this.error.set(null);
    this.form.reset({ nombre: m.nombre, correo: m.correo });
    this.modo.set('datos');
  }

  protected cancelar(): void {
    this.error.set(null);
    const m = this.sel() ?? this.miembros()[0];
    if (m) {
      this.seleccionar(m);
    } else {
      this.modo.set('ver');
    }
  }

  protected elegirRol(r: RolConsola): void {
    if (this.modo() === 'ver' && this.esYo()) {
      return;
    }
    this.rolElegido.set(r);
  }

  protected descartarRol(): void {
    const m = this.sel();
    if (m) {
      this.rolElegido.set(m.rol);
    }
  }

  // ---- Guardar ----

  protected async aplicarRol(): Promise<void> {
    const m = this.sel();
    if (!m) {
      return;
    }
    await this.actualizar(m, { nombre: m.nombre, correo: m.correo, rol: this.rolElegido(), activo: m.activo },
      `Ahora es ${ROL_TEXTO[this.rolElegido()]}.`);
  }

  protected async guardarDatos(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    if (this.modo() === 'nuevo') {
      await this.crear(v.nombre.trim(), v.correo.trim());
      return;
    }
    const m = this.sel();
    if (m) {
      await this.actualizar(m, { nombre: v.nombre.trim(), correo: v.correo.trim(), rol: m.rol, activo: m.activo }, 'Datos actualizados.');
    }
  }

  protected async cambiarActivo(): Promise<void> {
    const m = this.sel();
    if (!m || this.esYo()) {
      return;
    }
    if (m.activo && !confirm(`¿Desactivar a ${m.nombre}? Deja de poder entrar a la consola al momento.`)) {
      return;
    }
    await this.actualizar(m, { nombre: m.nombre, correo: m.correo, rol: m.rol, activo: !m.activo },
      m.activo ? 'Usuario desactivado.' : 'Usuario activado.');
  }

  private async actualizar(m: MiembroConsola, body: { nombre: string; correo: string; rol: RolConsola; activo: boolean }, ok: string): Promise<void> {
    this.trabajando.set(true);
    this.error.set(null);
    try {
      await this.api.actualizarMiembro(m.adminId, body);
      this.avisos.ok(ok);
      this.modo.set('ver');
      await this.cargar();
    } catch (e) {
      this.error.set(e instanceof UiApiError ? e.message : 'No se pudo guardar.');
    } finally {
      this.trabajando.set(false);
    }
  }

  private async crear(nombre: string, correo: string): Promise<void> {
    this.trabajando.set(true);
    this.error.set(null);
    try {
      const r = await this.api.crearMiembro({ nombre, correo, rol: this.rolElegido(), activo: true });
      this.acceso.set(r.data ?? null);
      this.modalAcceso().abrir();
      this.modo.set('ver');
      if (r.data) {
        this.seleccionadoId.set(r.data.miembro.adminId);
      }
      await this.cargar();
    } catch (e) {
      this.error.set(e instanceof UiApiError ? e.message : 'No se pudo crear el usuario.');
    } finally {
      this.trabajando.set(false);
    }
  }

  protected async restablecer(): Promise<void> {
    const m = this.sel();
    if (!m || this.esYo() || !confirm(`¿Generar una contraseña temporal para ${m.nombre}? La que tiene deja de servir.`)) {
      return;
    }
    this.trabajando.set(true);
    try {
      const r = await this.api.restablecerMiembro(m.adminId);
      this.acceso.set(r.data ?? null);
      this.modalAcceso().abrir();
      await this.cargar();
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.trabajando.set(false);
    }
  }

  protected async copiarAcceso(): Promise<void> {
    const a = this.acceso();
    if (!a) {
      return;
    }
    const texto = `Entra en: ${a.direccion}\nCorreo: ${a.correo}\nContraseña temporal: ${a.contrasenaTemporal}`;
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

  // ---- Apoyo ----

  protected estado(m: MiembroConsola): { texto: string; clase: string } {
    if (!m.activo) {
      return { texto: 'Desactivado', clase: 'neutro' };
    }
    if (m.bloqueado) {
      return { texto: 'Bloqueado', clase: 'error' };
    }
    if (m.pendienteActivar) {
      return { texto: 'Sin activar', clase: 'aviso' };
    }
    return { texto: 'Activo', clase: 'ok' };
  }

  protected ultimoTexto(m: MiembroConsola): string {
    return m.ultimoAcceso ? haceCuanto(m.ultimoAcceso) : 'nunca ha entrado';
  }

  protected invalido(campo: 'nombre' | 'correo'): boolean {
    const c = this.form.controls[campo];
    return c.invalid && c.touched;
  }
}
