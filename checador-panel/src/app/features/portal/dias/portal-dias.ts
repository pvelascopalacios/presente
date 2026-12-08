import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { UiApiError } from '../../../core/api/api.models';
import { PortalDia, PortalSemana } from '../../../core/portal/portal.models';
import { PortalService } from '../../../core/portal/portal.service';
import { PanelLateral } from '../../../shared/panel-lateral/panel-lateral';
import { diaCorto, etiquetaDia, fechaLarga, horas, hoyIso, lunesDe, rango, sumarDias } from '../portal-formato';

/** Mis días: semana por semana, con la opción de pedir una aclaración de un día. */
@Component({
  selector: 'app-portal-dias',
  imports: [FormsModule, PanelLateral],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './portal-dias.html',
  styleUrl: './portal-dias.scss',
})
export class PortalDias implements OnInit {
  private readonly portal = inject(PortalService);

  protected readonly hoy = hoyIso();
  protected readonly lunes = signal(lunesDe(this.hoy));
  protected readonly semana = signal<PortalSemana | null>(null);
  protected readonly cargando = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly esActual = computed(() => this.lunes() === lunesDe(this.hoy));
  protected readonly limite = sumarDias(this.hoy, -90);
  protected readonly puedeAtras = computed(() => this.lunes() > this.limite);
  protected readonly titulo = computed(() => (this.esActual() ? 'Esta semana' : rango(this.lunes(), sumarDias(this.lunes(), 6))));
  protected readonly dias = computed(() => (this.semana()?.dias ?? []).filter((d) => d.fecha <= this.hoy).slice().reverse());

  // Aclaración
  protected readonly diaAclarar = signal<PortalDia | null>(null);
  protected mensaje = '';
  protected readonly enviando = signal(false);
  protected readonly errorAclarar = signal<string | null>(null);
  protected readonly aviso = signal<string | null>(null);

  async ngOnInit(): Promise<void> {
    await this.cargar();
  }

  protected async mover(semanas: number): Promise<void> {
    this.lunes.set(sumarDias(this.lunes(), semanas * 7));
    await this.cargar();
  }

  protected async cargar(): Promise<void> {
    this.cargando.set(true);
    this.error.set(null);
    try {
      const hasta = sumarDias(this.lunes(), 6);
      this.semana.set(await this.portal.dias(this.lunes(), hasta > this.hoy ? this.hoy : hasta));
    } catch (e) {
      this.error.set(e instanceof UiApiError ? e.message : 'No pudimos cargar tus días.');
    } finally {
      this.cargando.set(false);
    }
  }

  protected puedeAclarar(d: PortalDia): boolean {
    return !d.aclaracionPendiente && d.fecha >= this.limite && d.estado !== 'DESCANSO' && d.estado !== 'FESTIVO';
  }

  protected abrirAclaracion(d: PortalDia): void {
    this.mensaje = '';
    this.errorAclarar.set(null);
    this.diaAclarar.set(d);
  }

  protected cerrarAclaracion(): void {
    this.diaAclarar.set(null);
  }

  protected async enviarAclaracion(): Promise<void> {
    const d = this.diaAclarar();
    if (!d) {
      return;
    }
    const texto = this.mensaje.trim();
    if (texto.length < 5) {
      this.errorAclarar.set('Cuéntanos con más detalle qué no cuadra.');
      return;
    }
    this.enviando.set(true);
    this.errorAclarar.set(null);
    try {
      await this.portal.aclarar(d.fecha, texto);
      this.diaAclarar.set(null);
      this.aviso.set(`Listo. Recursos Humanos revisará tu ${diaCorto(d.fecha).toLowerCase()} y te contestará en Solicitudes.`);
      await this.cargar();
    } catch (e) {
      this.errorAclarar.set(e instanceof UiApiError ? e.message : 'No pudimos mandarla. Intenta de nuevo.');
    } finally {
      this.enviando.set(false);
    }
  }

  protected etiqueta(d: PortalDia): { texto: string; tono: string } {
    return etiquetaDia(d, d.fecha === this.hoy);
  }

  protected diaCorto(iso: string): string {
    return diaCorto(iso);
  }

  protected fechaLarga(iso: string): string {
    return fechaLarga(iso);
  }

  protected horas(m: number): string {
    return horas(m);
  }
}
