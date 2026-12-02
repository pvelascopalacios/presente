import { Component, computed, inject, OnInit, signal, viewChild } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { mensajeDe } from '../../../core/api/api-http.service';
import { UiApiError } from '../../../core/api/api.models';
import { AvisoService } from '../../../core/ui/aviso.service';
import { Modal } from '../../../shared/modal/modal';
import { ConsolaApi } from '../nucleo/consola.api';
import { ConsolaIcono } from '../nucleo/consola-icono';
import { AccesoContador, ContadorConsola, EmpresaNombre } from '../nucleo/consola.models';
import { fechaHora, haceCuanto } from '../nucleo/formato-consola';

type Filtro = 'TODOS' | 'SIN_ACTIVAR' | 'DESACTIVADOS';
type Pestana = 'EMPRESAS' | 'ACCESO';
/** ver: detalle de un contador · nuevo: alta · datos: editar nombre y correo. */
type Modo = 'ver' | 'nuevo' | 'datos';

const FILTROS: { id: Filtro; texto: string }[] = [
  { id: 'TODOS', texto: 'Todos' },
  { id: 'SIN_ACTIVAR', texto: 'Sin activar' },
  { id: 'DESACTIVADOS', texto: 'Desactivados' },
];

function iniciales(nombre: string): string {
  const p = nombre.replace(/^(c\.?p\.?|lic\.?|ing\.?)\s+/i, '').trim().split(/\s+/).filter((x) => x.length > 2);
  const base = p.length ? p : nombre.trim().split(/\s+/);
  return ((base[0]?.[0] ?? '') + (base.length > 1 ? base[1][0] : base[0]?.[1] ?? '')).toUpperCase() || '?';
}

function plural(n: number, uno: string, varios: string): string {
  return `${n} ${n === 1 ? uno : varios}`;
}

/**
 * Contadores externos: una cuenta que entra a varias empresas cliente. Lista a la izquierda y panel a la
 * derecha con dos pestañas: Empresas (a cuáles entra) y Acceso (contraseña, desactivar, qué puede hacer).
 */
@Component({
  selector: 'app-consola-contadores',
  imports: [ReactiveFormsModule, NgTemplateOutlet, Modal, ConsolaIcono],
  templateUrl: './consola-contadores.html',
  styleUrl: './consola-contadores.scss',
})
export class ConsolaContadores implements OnInit {
  private readonly api = inject(ConsolaApi);
  private readonly avisos = inject(AvisoService);

  protected readonly fechaHora = fechaHora;
  protected readonly haceCuanto = haceCuanto;
  protected readonly plural = plural;
  protected readonly iniciales = iniciales;
  protected readonly filtros = FILTROS;

  protected readonly contadores = signal<ContadorConsola[]>([]);
  protected readonly empresas = signal<EmpresaNombre[]>([]);
  protected readonly cargando = signal(true);
  protected readonly trabajando = signal(false);
  protected readonly filtro = signal<Filtro>('TODOS');
  protected readonly seleccionadoId = signal<number | null>(null);
  protected readonly modo = signal<Modo>('ver');
  protected readonly pestana = signal<Pestana>('EMPRESAS');
  protected readonly masAbierto = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly acceso = signal<AccesoContador | null>(null);

  /** Borrador de empresas elegidas (se guarda con "Guardar cambios"). */
  protected readonly elegidas = signal<Set<number>>(new Set());
  protected readonly filtroEmpresa = signal('');
  protected readonly soloElegidas = signal(false);

  private readonly modalAcceso = viewChild.required<Modal>('modalAcceso');

  protected readonly form = inject(FormBuilder).nonNullable.group({
    nombre: ['', [Validators.required, Validators.minLength(2), Validators.maxLength(120)]],
    correo: ['', [Validators.required, Validators.email]],
  });

  protected readonly sel = computed(() => {
    const id = this.seleccionadoId();
    return id ? (this.contadores().find((c) => c.contadorId === id) ?? null) : null;
  });

  protected readonly resumen = computed(() => {
    const activos = this.contadores().filter((c) => c.activo);
    const empresas = new Set(activos.flatMap((c) => c.empresas.map((e) => e.empresaId)));
    return { activos: activos.length, empresas: empresas.size };
  });

  protected readonly conteos = computed(() => {
    const l = this.contadores();
    return {
      TODOS: l.length,
      SIN_ACTIVAR: l.filter((c) => c.activo && c.pendienteActivar).length,
      DESACTIVADOS: l.filter((c) => !c.activo).length,
    } as Record<Filtro, number>;
  });

  protected readonly visibles = computed(() => {
    const f = this.filtro();
    return this.contadores().filter((c) =>
      f === 'TODOS' ? true : f === 'SIN_ACTIVAR' ? c.activo && c.pendienteActivar : !c.activo,
    );
  });

  protected readonly empresasVisibles = computed(() => {
    const q = normalizar(this.filtroEmpresa());
    const elegidas = this.elegidas();
    return this.empresas()
      .filter((e) => (!q || normalizar(e.nombre).includes(q)) && (!this.soloElegidas() || elegidas.has(e.empresaId)))
      .sort((a, b) => Number(elegidas.has(b.empresaId)) - Number(elegidas.has(a.empresaId)) || a.nombre.localeCompare(b.nombre));
  });

  /** Si el borrador de empresas difiere de lo guardado. */
  protected readonly hayCambios = computed(() => {
    const c = this.sel();
    if (!c || this.modo() !== 'ver') {
      return false;
    }
    const antes = new Set(c.empresas.map((e) => e.empresaId));
    const ahora = this.elegidas();
    return antes.size !== ahora.size || [...ahora].some((id) => !antes.has(id));
  });

  protected readonly whatsapp = computed(() => {
    const a = this.acceso();
    if (!a) {
      return '';
    }
    const texto =
      `Hola ${a.contador.nombre.split(' ')[0]}, ya tienes acceso a Presente para las empresas que atiendes.\n\n` +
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
      const [c, e] = await Promise.all([this.api.contadores(), this.api.empresasParaContador()]);
      this.contadores.set(c);
      this.empresas.set(e);
      const id = this.seleccionadoId();
      if (this.modo() === 'ver' && (!id || !c.some((x) => x.contadorId === id)) && c.length > 0) {
        this.seleccionar(c[0]);
      } else if (id) {
        const actual = c.find((x) => x.contadorId === id);
        if (actual && this.modo() === 'ver') {
          this.elegidas.set(new Set(actual.empresas.map((x) => x.empresaId)));
        }
      }
    } catch (err) {
      this.avisos.error(err);
    } finally {
      this.cargando.set(false);
    }
  }

  // ---- Selección y modos ----

  protected seleccionar(c: ContadorConsola): void {
    this.seleccionadoId.set(c.contadorId);
    this.modo.set('ver');
    this.pestana.set('EMPRESAS');
    this.masAbierto.set(false);
    this.error.set(null);
    this.elegidas.set(new Set(c.empresas.map((e) => e.empresaId)));
    this.filtroEmpresa.set('');
    this.soloElegidas.set(false);
  }

  protected nuevo(): void {
    this.seleccionadoId.set(null);
    this.modo.set('nuevo');
    this.error.set(null);
    this.form.reset({ nombre: '', correo: '' });
    this.elegidas.set(new Set());
    this.filtroEmpresa.set('');
    this.soloElegidas.set(false);
  }

  protected editarDatos(): void {
    const c = this.sel();
    if (!c) {
      return;
    }
    this.masAbierto.set(false);
    this.error.set(null);
    this.form.reset({ nombre: c.nombre, correo: c.correo });
    this.modo.set('datos');
  }

  protected cancelar(): void {
    this.error.set(null);
    const c = this.sel();
    if (c) {
      this.seleccionar(c);
    } else {
      this.modo.set('ver');
      const primero = this.contadores()[0];
      if (primero) {
        this.seleccionar(primero);
      }
    }
  }

  protected alternar(id: number): void {
    this.elegidas.update((s) => {
      const n = new Set(s);
      if (n.has(id)) {
        n.delete(id);
      } else {
        n.add(id);
      }
      return n;
    });
  }

  protected descartar(): void {
    const c = this.sel();
    if (c) {
      this.elegidas.set(new Set(c.empresas.map((e) => e.empresaId)));
    }
  }

  // ---- Guardar ----

  protected async guardarEmpresas(): Promise<void> {
    const c = this.sel();
    if (!c) {
      return;
    }
    await this.actualizar(c, { nombre: c.nombre, correo: c.correo, activo: c.activo }, 'Empresas actualizadas.');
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
    const c = this.sel();
    if (c) {
      await this.actualizar(c, { nombre: v.nombre.trim(), correo: v.correo.trim(), activo: c.activo }, 'Datos actualizados.');
    }
  }

  protected async cambiarActivo(): Promise<void> {
    const c = this.sel();
    if (!c) {
      return;
    }
    if (c.activo && !confirm(`¿Desactivar a ${c.nombre}? Deja de poder entrar a todas sus empresas al momento.`)) {
      return;
    }
    await this.actualizar(c, { nombre: c.nombre, correo: c.correo, activo: !c.activo }, c.activo ? 'Contador desactivado.' : 'Contador activado.');
  }

  private async actualizar(c: ContadorConsola, datos: { nombre: string; correo: string; activo: boolean }, ok: string): Promise<void> {
    this.trabajando.set(true);
    this.error.set(null);
    try {
      const r = await this.api.actualizarContador(c.contadorId, { ...datos, empresaIds: [...this.elegidas()] });
      this.avisos.ok(mensajeDe(r, ok));
      this.modo.set('ver');
      await this.cargar();
    } catch (err) {
      this.error.set(err instanceof UiApiError ? err.message : 'No se pudo guardar.');
    } finally {
      this.trabajando.set(false);
    }
  }

  private async crear(nombre: string, correo: string): Promise<void> {
    this.trabajando.set(true);
    this.error.set(null);
    try {
      const r = await this.api.crearContador({ nombre, correo, activo: true, empresaIds: [...this.elegidas()] });
      this.acceso.set(r.data ?? null);
      this.modalAcceso().abrir();
      this.modo.set('ver');
      if (r.data) {
        this.seleccionadoId.set(r.data.contador.contadorId);
      }
      await this.cargar();
    } catch (err) {
      this.error.set(err instanceof UiApiError ? err.message : 'No se pudo dar de alta.');
    } finally {
      this.trabajando.set(false);
    }
  }

  protected async restablecer(): Promise<void> {
    const c = this.sel();
    if (!c || !confirm(`¿Generar una contraseña temporal para ${c.nombre}? La actual deja de servir.`)) {
      return;
    }
    this.trabajando.set(true);
    try {
      const r = await this.api.restablecerContador(c.contadorId);
      this.acceso.set(r.data ?? null);
      this.modalAcceso().abrir();
      await this.cargar();
    } catch (err) {
      this.avisos.error(err);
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

  protected estado(c: ContadorConsola): { texto: string; clase: string } {
    if (!c.activo) {
      return { texto: 'Desactivado', clase: 'neutro' };
    }
    if (c.bloqueado) {
      return { texto: 'Bloqueado', clase: 'error' };
    }
    if (c.pendienteActivar) {
      return { texto: 'Sin activar', clase: 'aviso' };
    }
    return { texto: 'Activo', clase: 'ok' };
  }

  protected ultimoTexto(c: ContadorConsola): string {
    return c.ultimoAcceso ? `entró ${haceCuanto(c.ultimoAcceso)}` : 'nunca ha entrado';
  }

  protected tono(id: number): string {
    return `t${id % 6}`;
  }

  protected leerValor(e: Event): string {
    return (e.target as HTMLInputElement).value;
  }

  protected invalido(campo: 'nombre' | 'correo'): boolean {
    const c = this.form.controls[campo];
    return c.invalid && c.touched;
  }
}

function normalizar(s: string): string {
  return s.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().trim();
}
