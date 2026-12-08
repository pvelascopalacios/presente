import { FiltroPatron } from '../../../core/data/reporte-medida.api';
import { FiscalApi } from '../../../core/data/fiscal.api';
import { RazonSocial } from '../../../core/models/fiscal.models';
import { Component, computed, effect, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth/auth.service';
import { PanelApi } from '../../../core/data/panel.api';
import {
  ColumnaElegida,
  ColumnaReporte,
  ConfigReporte,
  NivelReporte,
  PlantillaReporte,
  ReporteMedidaApi,
  VistaPrevia,
} from '../../../core/data/reporte-medida.api';
import { Sucursal } from '../../../core/models/panel.models';
import { AvisoService } from '../../../core/ui/aviso.service';
import { ConsolaIcono } from '../../consola/nucleo/consola-icono';
import { periodosRapidos } from '../reportes';

const POR_OMISION: Record<NivelReporte, string[]> = {
  EMPLEADO: ['NUMERO', 'NOMBRE', 'AREA', 'DIAS_TRABAJADOS', 'FALTAS', 'TOTAL_MIN_RETARDO', 'TOTAL_HORAS_EXTRA'],
  DIA: ['NUMERO', 'NOMBRE', 'FECHA', 'ESTADO', 'ENTRADA', 'SALIDA', 'HORAS_TRABAJADAS', 'HORAS_EXTRA'],
};

/**
 * "Reporte a tu medida": columnas, orden, encabezados y formato a elección, con vista previa
 * y plantillas guardadas para la empresa. Descarga un CSV.
 */
@Component({
  selector: 'app-reporte-medida',
  imports: [RouterLink, ConsolaIcono],
  templateUrl: './reporte-medida.html',
  styleUrl: './reporte-medida.scss',
})
export class ReporteMedida implements OnInit {
  private readonly api = inject(ReporteMedidaApi);
  private readonly panel = inject(PanelApi);
  private readonly avisos = inject(AvisoService);
  private readonly route = inject(ActivatedRoute);
  protected readonly auth = inject(AuthService);

  protected readonly periodos = periodosRapidos();
  protected readonly desde = signal(this.periodos[2].desde);
  protected readonly hasta = signal(this.periodos[2].hasta);
  private readonly fiscalApi = inject(FiscalApi);
  protected readonly sucursales = signal<Sucursal[]>([]);
  protected readonly sucursalId = signal<number | null>(null);
  /** Patrón elegido: '' = todos, 'rs:<id>' una razón social, 'rp:<id>' un registro patronal. */
  protected readonly patron = signal('');
  protected readonly razones = signal<RazonSocial[]>([]);
  protected readonly filtroPatron = computed<FiltroPatron>(() => {
    const [tipo, id] = this.patron().split(':');
    return tipo === 'rs' ? { razonSocialId: Number(id) } : tipo === 'rp' ? { registroPatronalId: Number(id) } : {};
  });

  protected readonly catalogo = signal<ColumnaReporte[]>([]);
  protected readonly nivel = signal<NivelReporte>('EMPLEADO');
  protected readonly elegidas = signal<ColumnaElegida[]>([]);
  protected readonly formatoHoras = signal<'DECIMAL' | 'HHMM'>('DECIMAL');
  protected readonly separador = signal<'COMA' | 'PUNTO_Y_COMA'>('COMA');

  protected readonly plantillas = signal<PlantillaReporte[]>([]);
  protected readonly plantillaId = signal<number | null>(null);
  protected readonly guardandoComo = signal(false);
  protected readonly nombreNueva = signal('');
  protected readonly guardando = signal(false);

  protected readonly vista = signal<VistaPrevia | null>(null);
  protected readonly cargandoVista = signal(false);
  protected readonly errorVista = signal<string | null>(null);
  protected readonly descargando = signal(false);
  protected readonly arrastrando = signal<number | null>(null);
  protected readonly listo = signal(false);

  protected readonly periodoActivo = computed(() =>
    this.periodos.find((p) => p.desde === this.desde() && p.hasta === this.hasta())?.etiqueta ?? null,
  );
  protected readonly rangoInvalido = computed(() => this.hasta() < this.desde());

  /** Columnas que aplican al tipo de reporte, agrupadas para los chips. */
  protected readonly grupos = computed(() => {
    const n = this.nivel();
    const mapa = new Map<string, ColumnaReporte[]>();
    for (const c of this.catalogo()) {
      if (c.nivel === 'AMBOS' || c.nivel === n) {
        mapa.set(c.grupo, [...(mapa.get(c.grupo) ?? []), c]);
      }
    }
    return [...mapa.entries()].map(([grupo, columnas]) => ({ grupo, columnas }));
  });

  protected readonly titulos = computed(() => new Map(this.catalogo().map((c) => [c.id, c.titulo])));
  protected readonly plantillaActual = computed(() => this.plantillas().find((p) => p.plantillaId === this.plantillaId()) ?? null);

  protected readonly config = computed<ConfigReporte>(() => ({
    nivel: this.nivel(),
    columnas: this.elegidas(),
    formatoHoras: this.formatoHoras(),
    separador: this.separador(),
  }));

  private temporizador: ReturnType<typeof setTimeout> | null = null;

  constructor() {
    // Vista previa: se actualiza sola un momento después de cada cambio.
    effect(() => {
      const cfg = this.config();
      const desde = this.desde();
      const hasta = this.hasta();
      const suc = this.sucursalId();
      const pat = this.filtroPatron();
      if (!this.listo()) {
        return;
      }
      if (this.temporizador) {
        clearTimeout(this.temporizador);
      }
      this.temporizador = setTimeout(() => void this.cargarVista(cfg, desde, hasta, suc, pat), 400);
    });
  }

  async ngOnInit(): Promise<void> {
    const q = this.route.snapshot.queryParamMap;
    const d = q.get('desde');
    const h = q.get('hasta');
    if (d && h && /^\d{4}-\d{2}-\d{2}$/.test(d) && /^\d{4}-\d{2}-\d{2}$/.test(h)) {
      this.desde.set(d);
      this.hasta.set(h);
    }
    try {
      const [catalogo, plantillas] = await Promise.all([this.api.columnas(), this.api.plantillas()]);
      this.catalogo.set(catalogo);
      this.plantillas.set(plantillas);
      if (plantillas.length > 0) {
        this.aplicar(plantillas[0]);
      } else {
        this.elegidas.set(this.porOmision('EMPLEADO'));
      }
    } catch (e) {
      this.avisos.error(e);
    }
    void this.fiscalApi.listar().then((l) => this.razones.set(l.filter((r) => r.activo))).catch(() => undefined);
    try {
      this.sucursales.set((await this.panel.sucursales()).filter((s) => s.activo));
    } catch {
      // sin sucursales a la vista: el reporte sale de todas
    }
    this.listo.set(true);
  }

  // ---------------------------------------------------------------- periodo

  protected elegirPeriodo(desde: string, hasta: string): void {
    this.desde.set(desde);
    this.hasta.set(hasta);
  }

  protected leer(ev: Event): string {
    return (ev.target as HTMLInputElement | HTMLSelectElement).value;
  }

  // ---------------------------------------------------------------- columnas

  protected cambiarNivel(n: NivelReporte): void {
    if (n === this.nivel()) {
      return;
    }
    const aplican = new Set(this.catalogo().filter((c) => c.nivel === 'AMBOS' || c.nivel === n).map((c) => c.id));
    const quedan = this.elegidas().filter((c) => aplican.has(c.id));
    this.nivel.set(n);
    // si solo quedaron columnas del empleado, se completa con las de siempre de ese tipo
    const soloEmpleado = quedan.every((c) => this.catalogo().find((x) => x.id === c.id)?.nivel === 'AMBOS');
    this.elegidas.set(soloEmpleado ? [...quedan, ...this.porOmision(n).filter((c) => !quedan.some((q) => q.id === c.id))] : quedan);
  }

  protected elegida(id: string): boolean {
    return this.elegidas().some((c) => c.id === id);
  }

  protected alternar(c: ColumnaReporte): void {
    if (this.elegida(c.id)) {
      this.elegidas.update((l) => l.filter((x) => x.id !== c.id));
    } else {
      this.elegidas.update((l) => [...l, { id: c.id, encabezado: c.encabezado }]);
    }
  }

  protected renombrar(i: number, valor: string): void {
    this.elegidas.update((l) => l.map((c, j) => (j === i ? { ...c, encabezado: valor.slice(0, 40) } : c)));
  }

  protected quitar(i: number): void {
    this.elegidas.update((l) => l.filter((_, j) => j !== i));
  }

  protected mover(desde: number, hacia: number): void {
    const l = [...this.elegidas()];
    if (hacia < 0 || hacia >= l.length || desde === hacia) {
      return;
    }
    const [c] = l.splice(desde, 1);
    l.splice(hacia, 0, c);
    this.elegidas.set(l);
  }

  protected alIniciarArrastre(i: number, ev: DragEvent): void {
    this.arrastrando.set(i);
    ev.dataTransfer?.setData('text/plain', String(i));
    if (ev.dataTransfer) {
      ev.dataTransfer.effectAllowed = 'move';
    }
  }

  protected alPasarEncima(i: number, ev: DragEvent): void {
    ev.preventDefault();
    const desde = this.arrastrando();
    if (desde !== null && desde !== i) {
      this.mover(desde, i);
      this.arrastrando.set(i);
    }
  }

  protected alSoltar(ev: DragEvent): void {
    ev.preventDefault();
    this.arrastrando.set(null);
  }

  private porOmision(n: NivelReporte): ColumnaElegida[] {
    return POR_OMISION[n]
      .map((id) => this.catalogo().find((c) => c.id === id))
      .filter((c): c is ColumnaReporte => !!c)
      .map((c) => ({ id: c.id, encabezado: c.encabezado }));
  }

  // ---------------------------------------------------------------- plantillas

  protected elegirPlantilla(valor: string): void {
    const p = this.plantillas().find((x) => x.plantillaId === Number(valor));
    if (p) {
      this.aplicar(p);
    } else {
      this.plantillaId.set(null);
    }
  }

  private aplicar(p: PlantillaReporte): void {
    this.plantillaId.set(p.plantillaId);
    this.nivel.set(p.config.nivel);
    this.elegidas.set(p.config.columnas.map((c) => ({ ...c })));
    this.formatoHoras.set(p.config.formatoHoras);
    this.separador.set(p.config.separador);
  }

  protected async guardarCambios(): Promise<void> {
    const p = this.plantillaActual();
    if (!p) {
      return;
    }
    await this.guardarCon(async () => {
      const r = await this.api.actualizarPlantilla(p.plantillaId, p.nombre, this.config());
      this.plantillas.update((l) => l.map((x) => (x.plantillaId === p.plantillaId ? r.data! : x)));
      this.avisos.ok(r.messages?.[0] ?? 'Plantilla actualizada.');
    });
  }

  protected async guardarNueva(): Promise<void> {
    const nombre = this.nombreNueva().trim();
    if (nombre.length < 2) {
      this.avisos.info('Ponle nombre a la plantilla.');
      return;
    }
    await this.guardarCon(async () => {
      const r = await this.api.crearPlantilla(nombre, this.config());
      const p = r.data!;
      this.plantillas.update((l) => [...l, p].sort((a, b) => a.nombre.localeCompare(b.nombre, 'es')));
      this.plantillaId.set(p.plantillaId);
      this.guardandoComo.set(false);
      this.nombreNueva.set('');
      this.avisos.ok(r.messages?.[0] ?? 'Plantilla guardada.');
    });
  }

  protected async borrarPlantilla(): Promise<void> {
    const p = this.plantillaActual();
    if (!p || !confirm(`¿Borrar la plantilla "${p.nombre}"? Nadie de tu empresa podrá usarla después.`)) {
      return;
    }
    await this.guardarCon(async () => {
      const r = await this.api.borrarPlantilla(p.plantillaId);
      this.plantillas.update((l) => l.filter((x) => x.plantillaId !== p.plantillaId));
      this.plantillaId.set(null);
      this.avisos.ok(r.messages?.[0] ?? 'Plantilla borrada.');
    });
  }

  private async guardarCon(accion: () => Promise<void>): Promise<void> {
    if (this.elegidas().length === 0) {
      this.avisos.info('Elige al menos una columna.');
      return;
    }
    this.guardando.set(true);
    try {
      await accion();
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.guardando.set(false);
    }
  }

  // ---------------------------------------------------------------- vista previa y descarga

  private async cargarVista(cfg: ConfigReporte, desde: string, hasta: string, suc: number | null, pat: FiltroPatron): Promise<void> {
    if (cfg.columnas.length === 0 || hasta < desde) {
      this.vista.set(null);
      return;
    }
    this.cargandoVista.set(true);
    this.errorVista.set(null);
    try {
      this.vista.set(await this.api.vistaPrevia(cfg, desde, hasta, suc, pat));
    } catch (e) {
      this.vista.set(null);
      this.errorVista.set(e instanceof Error ? e.message : 'No se pudo armar la vista previa.');
    } finally {
      this.cargandoVista.set(false);
    }
  }

  protected async descargar(): Promise<void> {
    if (this.elegidas().length === 0) {
      this.avisos.info('Elige al menos una columna.');
      return;
    }
    if (this.rangoInvalido()) {
      this.avisos.info('La fecha final no puede ser anterior a la inicial.');
      return;
    }
    this.descargando.set(true);
    try {
      await this.api.descargar(this.config(), this.desde(), this.hasta(), this.sucursalId(), this.filtroPatron());
      this.avisos.ok('Reporte descargado.');
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.descargando.set(false);
    }
  }

  protected fechaCorta(iso: string): string {
    const [a, m, d] = iso.split('-').map(Number);
    return new Date(a, m - 1, d).toLocaleDateString('es-MX', { day: 'numeric', month: 'long' });
  }
}
