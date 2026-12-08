import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { UiApiError } from '../../../core/api/api.models';
import { PortalDia, PortalResumen, PortalSolicitud } from '../../../core/portal/portal.models';
import { PortalService } from '../../../core/portal/portal.service';
import { diaCorto, etiquetaDia, etiquetaSolicitud, fechaLarga, horas, hoyIso, rango } from '../portal-formato';

/** Inicio del empleado: hoy, su semana, su saldo de vacaciones y sus últimas solicitudes. */
@Component({
  selector: 'app-portal-inicio',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './portal-inicio.html',
  styleUrl: './portal-inicio.scss',
})
export class PortalInicio implements OnInit {
  private readonly portal = inject(PortalService);

  protected readonly datos = signal<PortalResumen | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly hoy = hoyIso();

  protected readonly saludo = computed(() => {
    const h = new Date().getHours();
    return h < 12 ? 'Buenos días' : h < 19 ? 'Buenas tardes' : 'Buenas noches';
  });
  protected readonly fechaHoy = computed(() => {
    const t = new Date().toLocaleDateString('es-MX', { weekday: 'long', day: 'numeric', month: 'long' });
    return t.charAt(0).toUpperCase() + t.slice(1);
  });
  protected readonly primerNombre = computed(() => (this.datos()?.empleado.nombreCorto ?? '').split(' ')[0]);
  protected readonly diasSemana = computed(() => (this.datos()?.semana.dias ?? []).filter((d) => d.fecha <= this.hoy).slice().reverse());
  protected readonly ultimas = computed(() => (this.datos()?.solicitudes ?? []).slice(0, 4));

  async ngOnInit(): Promise<void> {
    await this.cargar();
  }

  protected async cargar(): Promise<void> {
    this.error.set(null);
    try {
      this.datos.set(await this.portal.resumen());
    } catch (e) {
      this.error.set(e instanceof UiApiError ? e.message : 'No pudimos cargar tu información.');
    }
  }

  protected horas(m: number): string {
    return horas(m);
  }

  protected diaCorto(iso: string): string {
    return diaCorto(iso);
  }

  protected fechaLarga(iso: string): string {
    return fechaLarga(iso);
  }

  protected rango(s: PortalSolicitud): string {
    return rango(s.desde, s.hasta);
  }

  protected etiqueta(d: PortalDia): { texto: string; tono: string } {
    return etiquetaDia(d, d.fecha === this.hoy);
  }

  protected etiquetaSolicitud(s: PortalSolicitud): { texto: string; tono: string } {
    return etiquetaSolicitud(s);
  }
}
