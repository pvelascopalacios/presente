import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { mensajeDe } from '../../../core/api/api-http.service';
import { UiApiError } from '../../../core/api/api.models';
import { RolRotativoApi } from '../../../core/data/rol-rotativo.api';
import { Turno } from '../../../core/models/empleado.models';
import { GrupoRolRequest, RolRotativo, TipoRol } from '../../../core/models/rol-rotativo.models';
import { AvisoService } from '../../../core/ui/aviso.service';
import { diaCorto, fechaNumerica, hoyIso, lunesDe, sumarDias } from '../../../core/ui/formato';
import { celdaRol, es24, horarioCorto } from '../../../core/ui/rol-calendario';
import { PanelLateral } from '../../../shared/panel-lateral/panel-lateral';
import { ConsolaIcono } from '../../consola/nucleo/consola-icono';

interface GrupoForm {
  grupoId: number | null;
  nombre: string;
  fechaInicio: string;
  activo: boolean;
  personas: number;
}

const LETRAS = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ';

/** Atajos del ciclo por días: cuántos días trabaja y cuántos descansa. */
const ATAJOS: { texto: string; trabaja: number; descansa: number }[] = [
  { texto: '24×48', trabaja: 1, descansa: 2 },
  { texto: '24×24', trabaja: 1, descansa: 1 },
  { texto: '4×3', trabaja: 4, descansa: 3 },
  { texto: '6×1', trabaja: 6, descansa: 1 },
];

/** Pestaña "Roles rotativos" de Turnos y festivos: lista, editor y vista de la semana por grupo. */
@Component({
  selector: 'app-roles-rotativos',
  imports: [PanelLateral, ConsolaIcono],
  templateUrl: './roles-rotativos.html',
  styleUrl: './roles-rotativos.scss',
})
export class RolesRotativos implements OnInit {
  private readonly api = inject(RolRotativoApi);
  private readonly avisos = inject(AvisoService);

  /** Turnos de la empresa (los pasa la página). */
  readonly turnos = input.required<Turno[]>();

  protected readonly roles = signal<RolRotativo[]>([]);
  protected readonly cargando = signal(true);
  protected readonly verInactivos = signal(false);
  protected readonly atajos = ATAJOS;

  protected readonly turnosActivos = computed(() => this.turnos().filter((t) => t.activo));
  private readonly turnosMapa = computed(() => new Map(this.turnos().map((t) => [t.turnoId, t])));

  protected readonly visibles = computed(() => this.roles().filter((r) => r.activo || this.verInactivos()));
  protected readonly inactivos = computed(() => this.roles().filter((r) => !r.activo).length);

  // ---------- Editor ----------
  protected readonly abierto = signal(false);
  protected readonly editando = signal<RolRotativo | null>(null);
  protected readonly nombre = signal('');
  protected readonly tipo = signal<TipoRol>('DIAS');
  protected readonly pasos = signal<(number | null)[]>([]);
  protected readonly grupos = signal<GrupoForm[]>([]);
  protected readonly guardando = signal(false);
  protected readonly error = signal<string | null>(null);

  /** Semana que se ve en la vista previa (lunes). */
  protected readonly semana = signal(lunesDe(hoyIso()));
  protected readonly diasSemana = computed(() => Array.from({ length: 7 }, (_, i) => sumarDias(this.semana(), i)));

  protected readonly hay24 = computed(() => this.pasos().some((id) => id !== null && es24(this.turnosMapa().get(id))));
  protected readonly sinDescanso = computed(() => this.tipo() === 'DIAS' && this.pasos().length > 0 && this.pasos().every((p) => p !== null));

  /** Qué toca a cada grupo activo cada día de la semana elegida. */
  protected readonly vista = computed(() => {
    const pasos = this.pasos();
    const mapa = this.turnosMapa();
    return this.grupos()
      .filter((g) => g.activo && g.fechaInicio)
      .map((g) => ({
        nombre: g.nombre,
        dias: this.diasSemana().map((d) => {
          const c = celdaRol(this.tipo(), pasos, mapa, g.fechaInicio, d);
          const color = c.descanso || !c.turno ? 'descanso' : 'turno-' + (this.colorDe(c.turno.turnoId));
          return {
            fecha: d,
            clase: color,
            texto: c.descanso || !c.turno ? 'Descanso' : c.turno.nombre,
            corto: c.descanso || !c.turno ? '—' : this.corto(c.turno),
          };
        }),
      }));
  });

  ngOnInit(): void {
    void this.cargar();
  }

  private async cargar(): Promise<void> {
    this.cargando.set(true);
    try {
      this.roles.set(await this.api.listar());
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.cargando.set(false);
    }
  }

  // ---------- Lista ----------

  protected tipoTexto(r: RolRotativo): string {
    const n = r.pasos.length;
    return r.tipo === 'DIAS' ? `Por días · ciclo de ${n} ${n === 1 ? 'día' : 'días'}` : `Cambia cada semana · ${n} ${n === 1 ? 'semana' : 'semanas'}`;
  }

  protected gruposActivos(r: RolRotativo): number {
    return r.grupos.filter((g) => g.activo).length;
  }

  // ---------- Editor ----------

  nuevo(): void {
    this.editando.set(null);
    this.nombre.set('');
    this.tipo.set('DIAS');
    const primero = this.turnosActivos()[0]?.turnoId ?? null;
    this.pasos.set([primero, null, null]);
    const hoy = hoyIso();
    this.grupos.set([0, 1, 2].map((i) => ({ grupoId: null, nombre: LETRAS[i], fechaInicio: sumarDias(hoy, i), activo: true, personas: 0 })));
    this.semana.set(lunesDe(hoy));
    this.error.set(null);
    this.abierto.set(true);
  }

  protected editar(r: RolRotativo): void {
    this.editando.set(r);
    this.nombre.set(r.nombre);
    this.tipo.set(r.tipo);
    this.pasos.set(r.pasos.map((p) => p.turnoId));
    this.grupos.set(r.grupos.map((g) => ({ ...g })));
    this.semana.set(lunesDe(hoyIso()));
    this.error.set(null);
    this.abierto.set(true);
  }

  protected cerrar(): void {
    this.abierto.set(false);
  }

  protected elegirTipo(t: TipoRol): void {
    if (this.tipo() === t) {
      return;
    }
    this.tipo.set(t);
    if (t === 'SEMANAS') {
      // Por semanas: un turno por semana; los grupos arrancan en lunes consecutivos.
      const activos = this.turnosActivos().slice(0, 3).map((x) => x.turnoId);
      this.pasos.set(activos.length > 0 ? activos : [null]);
      const lunes = lunesDe(hoyIso());
      this.grupos.update((l) => l.map((g, i) => (g.grupoId ? g : { ...g, fechaInicio: sumarDias(lunes, -7 * i) })));
    } else {
      this.aplicarAtajo(ATAJOS[0].trabaja, ATAJOS[0].descansa);
      const hoy = hoyIso();
      this.grupos.update((l) => l.map((g, i) => (g.grupoId ? g : { ...g, fechaInicio: sumarDias(hoy, i) })));
    }
  }

  protected aplicarAtajo(trabaja: number, descansa: number): void {
    const turno = this.pasos().find((p) => p !== null) ?? this.turnosActivos()[0]?.turnoId ?? null;
    this.pasos.set([...Array(trabaja).fill(turno), ...Array(descansa).fill(null)]);
  }

  protected etiquetaPaso(i: number): string {
    return this.tipo() === 'DIAS' ? `Día ${i + 1}` : `Semana ${i + 1}`;
  }

  protected cambiarPaso(i: number, valor: string): void {
    const id = valor === '' ? null : Number(valor);
    this.pasos.update((l) => l.map((p, j) => (j === i ? id : p)));
  }

  protected agregarPaso(): void {
    if (this.pasos().length >= 60) {
      return;
    }
    this.pasos.update((l) => [...l, this.tipo() === 'DIAS' ? null : (l[l.length - 1] ?? null)]);
  }

  protected quitarPaso(i: number): void {
    if (this.pasos().length <= 1) {
      return;
    }
    this.pasos.update((l) => l.filter((_, j) => j !== i));
  }

  protected agregarGrupo(): void {
    const l = this.grupos();
    if (l.length >= 26) {
      return;
    }
    const usados = new Set(l.map((g) => g.nombre));
    const nombre = [...LETRAS].find((x) => !usados.has(x)) ?? String(l.length + 1);
    const ultimo = l[l.length - 1]?.fechaInicio ?? hoyIso();
    const inicio = this.tipo() === 'DIAS' ? sumarDias(ultimo, 1) : sumarDias(ultimo, -7);
    this.grupos.set([...l, { grupoId: null, nombre, fechaInicio: inicio, activo: true, personas: 0 }]);
  }

  protected quitarGrupo(i: number): void {
    const g = this.grupos()[i];
    if (g.grupoId) {
      // Un grupo guardado no se borra: se desactiva (su historial se conserva).
      this.grupos.update((l) => l.map((x, j) => (j === i ? { ...x, activo: !x.activo } : x)));
    } else {
      this.grupos.update((l) => l.filter((_, j) => j !== i));
    }
  }

  protected cambiarGrupo(i: number, campo: 'nombre' | 'fechaInicio', valor: string): void {
    this.grupos.update((l) => l.map((g, j) => (j === i ? { ...g, [campo]: valor } : g)));
  }

  protected moverSemana(n: number): void {
    this.semana.set(sumarDias(this.semana(), 7 * n));
  }

  protected async guardar(): Promise<void> {
    const nombre = this.nombre().trim();
    if (nombre.length < 2) {
      this.error.set('Ponle nombre al rol.');
      return;
    }
    if (!this.pasos().some((p) => p !== null)) {
      this.error.set('El ciclo necesita al menos un turno de trabajo.');
      return;
    }
    if (this.sinDescanso()) {
      this.error.set('El ciclo necesita al menos un día de descanso (art. 69 LFT).');
      return;
    }
    if (this.grupos().some((g) => !g.nombre.trim() || !g.fechaInicio)) {
      this.error.set('Cada grupo necesita nombre y fecha de inicio.');
      return;
    }
    const body = {
      nombre,
      tipo: this.tipo(),
      pasos: this.pasos(),
      grupos: this.grupos().map<GrupoRolRequest>((g) => ({
        grupoId: g.grupoId,
        nombre: g.nombre.trim(),
        fechaInicio: g.fechaInicio,
        activo: g.activo,
      })),
    };
    this.guardando.set(true);
    this.error.set(null);
    try {
      const actual = this.editando();
      const r = actual ? await this.api.actualizar(actual.rolId, body) : await this.api.crear(body);
      this.avisos.ok(mensajeDe(r, 'Rol guardado.'));
      this.abierto.set(false);
      await this.cargar();
    } catch (e) {
      this.error.set(e instanceof UiApiError ? e.message : 'No se pudo guardar el rol.');
    } finally {
      this.guardando.set(false);
    }
  }

  protected async cambiarEstado(r: RolRotativo): Promise<void> {
    if (r.activo && !confirm(`¿Desactivar "${r.nombre}"? Ya no se podrán asignar personas a sus grupos.`)) {
      return;
    }
    try {
      const res = await this.api.estado(r.rolId, !r.activo);
      this.avisos.ok(mensajeDe(res, 'Listo.'));
      this.abierto.set(false);
      await this.cargar();
    } catch (e) {
      this.avisos.error(e);
    }
  }

  // ---------- Formato ----------

  protected horario(t: Turno): string {
    return horarioCorto(t);
  }

  protected diaCorto(iso: string): string {
    return diaCorto(iso);
  }

  protected fecha(iso: string): string {
    return fechaNumerica(iso);
  }

  protected valor(e: Event): string {
    return (e.target as HTMLInputElement).value;
  }

  /** Mismo color para el mismo turno (hasta 4 colores distintos). */
  protected colorDe(turnoId: number): number {
    const ids = [...new Set(this.pasos().filter((p): p is number => p !== null))];
    return (ids.indexOf(turnoId) % 4) + 1;
  }

  private corto(t: Turno): string {
    if (es24(t)) {
      return '24 h';
    }
    return t.horaEntrada.slice(0, 5) + '–' + t.horaSalida.slice(0, 5);
  }
}
