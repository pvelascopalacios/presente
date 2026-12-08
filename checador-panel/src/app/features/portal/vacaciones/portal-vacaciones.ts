import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { UiApiError } from '../../../core/api/api.models';
import { PortalIncidencia, PortalVacaciones as Vacaciones } from '../../../core/portal/portal.models';
import { PortalService } from '../../../core/portal/portal.service';
import { fechaLarga, rango } from '../portal-formato';

/** Vacaciones: cuántos días tiene, cómo se calculan y las que ya pidió. */
@Component({
  selector: 'app-portal-vacaciones',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './portal-vacaciones.html',
  styleUrl: './portal-vacaciones.scss',
})
export class PortalVacaciones implements OnInit {
  private readonly portal = inject(PortalService);

  protected readonly datos = signal<Vacaciones | null>(null);
  protected readonly error = signal<string | null>(null);

  /** Proporciones de la barra: tomados, en revisión y disponibles sobre lo ganado. */
  protected readonly barra = computed(() => {
    const v = this.datos();
    if (!v) {
      return { tomados: 0, tramite: 0, libres: 0 };
    }
    const total = Math.max(v.tomados + v.enTramite + Math.max(v.disponibles, 0), 1);
    return {
      tomados: (v.tomados / total) * 100,
      tramite: (v.enTramite / total) * 100,
      libres: (Math.max(v.disponibles, 0) / total) * 100,
    };
  });

  async ngOnInit(): Promise<void> {
    try {
      this.datos.set(await this.portal.vacaciones());
    } catch (e) {
      this.error.set(e instanceof UiApiError ? e.message : 'No pudimos cargar tus vacaciones.');
    }
  }

  protected rango(i: PortalIncidencia): string {
    return rango(i.fechaInicio, i.fechaFin);
  }

  protected fechaLarga(iso: string): string {
    return fechaLarga(iso);
  }

  protected estado(i: PortalIncidencia): { texto: string; tono: string } {
    switch (i.estado) {
      case 'SOLICITADA':
        return { texto: 'En revisión', tono: 'lila' };
      case 'APROBADA':
        return { texto: 'Aprobada', tono: 'ok' };
      case 'RECHAZADA':
        return { texto: 'Rechazada', tono: 'error' };
      default:
        return { texto: 'Cancelada', tono: 'neutro' };
    }
  }
}
