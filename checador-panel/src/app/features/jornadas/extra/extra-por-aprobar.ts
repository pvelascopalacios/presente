import { ChangeDetectionStrategy, Component, computed, inject, OnInit, output, signal } from '@angular/core';
import { ApiHttpService, mensajeDe } from '../../../core/api/api-http.service';
import { AuthService } from '../../../core/auth/auth.service';
import { DiaExtra, RevisionExtra } from '../../../core/models/jornada.models';
import { AvisoService } from '../../../core/ui/aviso.service';
import { duracion } from '../../../core/ui/formato';

type Vista = 'PENDIENTES' | 'REVISADAS';
type Accion = 'PARTE' | 'NO';

const DIAS_ATRAS = 45;

function iso(d: Date): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/**
 * Jornadas y alertas → Extra por aprobar. El jefe aprueba la extra completa, en parte o no la autoriza;
 * a nómina solo pasa lo aprobado. Lo revisado queda en el historial con quién y por qué.
 */
@Component({
  selector: 'app-extra-por-aprobar',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './extra-por-aprobar.html',
  styleUrl: './extra-por-aprobar.scss',
})
export class ExtraPorAprobar implements OnInit {
  private readonly api = inject(ApiHttpService);
  private readonly auth = inject(AuthService);
  private readonly avisos = inject(AvisoService);

  /** Cuántos días esperan revisión (para la pestaña). */
  readonly pendientes = output<number>();

  protected readonly vista = signal<Vista>('PENDIENTES');
  protected readonly dias = signal<DiaExtra[]>([]);
  protected readonly cargando = signal(true);
  protected readonly guardando = signal(false);
  protected readonly seleccion = signal<Set<string>>(new Set());
  /** Fila abierta para aprobar en parte o no autorizar. */
  protected readonly abierta = signal<{ clave: string; accion: Accion } | null>(null);
  protected readonly horas = signal(0);
  protected readonly minutos = signal(0);
  protected readonly motivo = signal('');
  protected readonly error = signal<string | null>(null);

  protected readonly aprueba = computed(() => !this.auth.esContador() && this.auth.puede('CHECADAS_APROBAR'));
  protected readonly totalPendiente = computed(() => this.dias().reduce((a, d) => a + d.minutosExtra, 0));
  protected readonly todosElegidos = computed(
    () => this.dias().length > 0 && this.dias().every((d) => this.seleccion().has(this.clave(d))),
  );

  protected readonly duracion = duracion;

  ngOnInit(): void {
    void this.cargar();
  }

  protected async cambiarVista(v: Vista): Promise<void> {
    this.vista.set(v);
    await this.cargar();
  }

  private async cargar(): Promise<void> {
    this.cargando.set(true);
    this.abierta.set(null);
    this.seleccion.set(new Set());
    const hoy = new Date();
    const desde = new Date(hoy);
    desde.setDate(hoy.getDate() - DIAS_ATRAS);
    try {
      const lista = await this.api.get<DiaExtra[]>('/api/horas-extra', {
        desde: iso(desde),
        hasta: iso(hoy),
        pendientes: this.vista() === 'PENDIENTES',
      });
      this.dias.set(this.vista() === 'REVISADAS' ? [...lista].reverse() : lista);
      if (this.vista() === 'PENDIENTES') {
        this.pendientes.emit(lista.length);
      }
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.cargando.set(false);
    }
  }

  protected clave(d: DiaExtra): string {
    return `${d.empleadoId}:${d.fecha}`;
  }

  protected fecha(f: string): string {
    return new Date(f + 'T12:00:00').toLocaleDateString('es-MX', { weekday: 'short', day: 'numeric', month: 'short' });
  }

  protected alternar(d: DiaExtra): void {
    const k = this.clave(d);
    this.seleccion.update((s) => {
      const n = new Set(s);
      if (n.has(k)) {
        n.delete(k);
      } else {
        n.add(k);
      }
      return n;
    });
  }

  protected alternarTodos(): void {
    this.seleccion.set(this.todosElegidos() ? new Set() : new Set(this.dias().map((d) => this.clave(d))));
  }

  protected abrir(d: DiaExtra, accion: Accion): void {
    this.abierta.set({ clave: this.clave(d), accion });
    const mitad = accion === 'PARTE' ? Math.floor(d.minutosExtra / 2 / 15) * 15 : 0;
    this.horas.set(Math.floor(mitad / 60));
    this.minutos.set(mitad % 60);
    this.motivo.set('');
    this.error.set(null);
  }

  protected cerrar(): void {
    this.abierta.set(null);
    this.error.set(null);
  }

  protected async aprobar(d: DiaExtra): Promise<void> {
    await this.enviar([{ empleadoId: d.empleadoId, fecha: d.fecha, minutosAprobados: d.minutosExtra, motivo: null }]);
  }

  protected async aprobarSeleccion(): Promise<void> {
    const elegidos = this.dias().filter((d) => this.seleccion().has(this.clave(d)));
    await this.enviar(elegidos.map((d) => ({ empleadoId: d.empleadoId, fecha: d.fecha, minutosAprobados: d.minutosExtra, motivo: null })));
  }

  protected async confirmar(d: DiaExtra): Promise<void> {
    const a = this.abierta();
    if (!a) {
      return;
    }
    const motivo = this.motivo().trim();
    if (!motivo) {
      this.error.set('Escribe el motivo: queda en el historial y lo verá RH.');
      return;
    }
    let aprobados = 0;
    if (a.accion === 'PARTE') {
      aprobados = Math.round(Number(this.horas()) || 0) * 60 + Math.round(Number(this.minutos()) || 0);
      if (aprobados <= 0 || aprobados >= d.minutosExtra) {
        this.error.set(`Indica una parte mayor a 0 y menor a ${duracion(d.minutosExtra)}.`);
        return;
      }
    }
    await this.enviar([{ empleadoId: d.empleadoId, fecha: d.fecha, minutosAprobados: aprobados, motivo }]);
  }

  private async enviar(lista: RevisionExtra[]): Promise<void> {
    if (lista.length === 0 || this.guardando()) {
      return;
    }
    this.guardando.set(true);
    try {
      const r = await this.api.postRaw<{ revisados: number; omitidos: string[] }>('/api/horas-extra/revisar', { dias: lista });
      if (r.data && r.data.omitidos.length > 0) {
        this.avisos.info((r.messages ?? []).join(' '));
      } else {
        this.avisos.ok(mensajeDe(r, 'Revisado.'));
      }
      await this.cargar();
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.guardando.set(false);
    }
  }

  protected etiqueta(d: DiaExtra): { texto: string; clase: string } {
    switch (d.estado) {
      case 'APROBADA':
        return { texto: `Aprobada ${duracion(d.minutosAprobados)}`, clase: 'ok' };
      case 'PARCIAL':
        return { texto: `Aprobada ${duracion(d.minutosAprobados)} de ${duracion(d.minutosExtra)}`, clase: 'aviso' };
      case 'NO_AUTORIZADA':
        return { texto: `No autorizada ${duracion(d.minutosExtra)}`, clase: 'neutro' };
      default:
        return { texto: 'Por aprobar', clase: 'info' };
    }
  }

  protected leer(e: Event): string {
    return (e.target as HTMLInputElement).value;
  }
}
