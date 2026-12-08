import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { UiApiError } from '../../../core/api/api.models';
import { PortalTipo } from '../../../core/portal/portal.models';
import { PortalService } from '../../../core/portal/portal.service';
import { hoyIso, rango, sumarDias } from '../portal-formato';

/** Pedir vacaciones o permiso: elige qué, las fechas y, si hace falta, el folio. RH lo aprueba. */
@Component({
  selector: 'app-portal-pedir',
  imports: [FormsModule, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './portal-pedir.html',
  styleUrl: './portal-pedir.scss',
})
export class PortalPedir implements OnInit {
  private readonly portal = inject(PortalService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  protected readonly tipos = signal<PortalTipo[]>([]);
  protected readonly tipoId = signal<number | null>(null);
  protected readonly desde = signal(hoyIso());
  protected readonly hasta = signal(hoyIso());
  protected folio = '';
  protected comentario = '';

  protected readonly disponibles = signal<number | null>(null);
  protected readonly laborables = signal<number | null>(null);
  protected readonly calculando = signal(false);
  protected readonly enviando = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly cargado = signal(false);

  protected readonly minimo = sumarDias(hoyIso(), -30);
  protected readonly tipo = computed(() => this.tipos().find((t) => t.tipoIncidenciaId === this.tipoId()) ?? null);
  protected readonly rangoTexto = computed(() => (this.desde() && this.hasta() && this.hasta() >= this.desde() ? rango(this.desde(), this.hasta()) : ''));
  protected readonly excede = computed(() => {
    const t = this.tipo();
    const d = this.disponibles();
    const l = this.laborables();
    return !!t?.descuentaVacaciones && d !== null && l !== null && l > d;
  });

  private consulta = 0;

  async ngOnInit(): Promise<void> {
    try {
      const [tipos, vac] = await Promise.all([this.portal.tipos(), this.portal.vacaciones()]);
      this.tipos.set(tipos);
      this.disponibles.set(vac.disponibles);
      const quiereVacaciones = this.route.snapshot.queryParamMap.has('vacaciones');
      const inicial = quiereVacaciones ? tipos.find((t) => t.descuentaVacaciones) : tipos[0];
      this.tipoId.set(inicial?.tipoIncidenciaId ?? null);
      await this.recalcular();
    } catch (e) {
      this.error.set(e instanceof UiApiError ? e.message : 'No pudimos cargar las opciones.');
    } finally {
      this.cargado.set(true);
    }
  }

  protected elegir(t: PortalTipo): void {
    this.tipoId.set(t.tipoIncidenciaId);
    this.error.set(null);
  }

  protected async cambiarDesde(v: string): Promise<void> {
    this.desde.set(v);
    if (!this.hasta() || this.hasta() < v) {
      this.hasta.set(v);
    }
    await this.recalcular();
  }

  protected async cambiarHasta(v: string): Promise<void> {
    this.hasta.set(v);
    await this.recalcular();
  }

  private async recalcular(): Promise<void> {
    const desde = this.desde();
    const hasta = this.hasta();
    if (!desde || !hasta || hasta < desde) {
      this.laborables.set(null);
      return;
    }
    const n = ++this.consulta;
    this.calculando.set(true);
    try {
      const dias = await this.portal.diasLaborables(desde, hasta);
      if (n === this.consulta) {
        this.laborables.set(dias);
      }
    } catch {
      if (n === this.consulta) {
        this.laborables.set(null);
      }
    } finally {
      if (n === this.consulta) {
        this.calculando.set(false);
      }
    }
  }

  protected async enviar(): Promise<void> {
    const t = this.tipo();
    if (!t) {
      this.error.set('Elige qué necesitas.');
      return;
    }
    if (!this.desde() || !this.hasta() || this.hasta() < this.desde()) {
      this.error.set('Revisa las fechas: la final no puede ser antes de la inicial.');
      return;
    }
    if (t.requiereFolio && !this.folio.trim()) {
      this.error.set(`Para ${t.nombre.toLowerCase()} escribe el folio.`);
      return;
    }
    if (this.laborables() === 0) {
      this.error.set('En esas fechas no tienes días de trabajo.');
      return;
    }
    this.enviando.set(true);
    this.error.set(null);
    try {
      await this.portal.pedir({
        tipoIncidenciaId: t.tipoIncidenciaId,
        fechaInicio: this.desde(),
        fechaFin: this.hasta(),
        folio: this.folio.trim() || null,
        comentario: this.comentario.trim() || null,
      });
      await this.router.navigate(['/mi/solicitudes']);
    } catch (e) {
      this.error.set(e instanceof UiApiError ? e.message : 'No pudimos mandar tu solicitud. Intenta de nuevo.');
    } finally {
      this.enviando.set(false);
    }
  }
}
