import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { UiApiError } from '../../../core/api/api.models';
import { PortalSolicitud } from '../../../core/portal/portal.models';
import { PortalService } from '../../../core/portal/portal.service';
import { etiquetaSolicitud, rango } from '../portal-formato';

type Filtro = 'todas' | 'revision' | 'resueltas';

/** Solicitudes: permisos, vacaciones y aclaraciones del empleado, con su respuesta. */
@Component({
  selector: 'app-portal-solicitudes',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './portal-solicitudes.html',
  styleUrl: './portal-solicitudes.scss',
})
export class PortalSolicitudes implements OnInit {
  private readonly portal = inject(PortalService);

  protected readonly lista = signal<PortalSolicitud[]>([]);
  protected readonly cargado = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly filtro = signal<Filtro>('todas');
  protected readonly cancelando = signal<number | null>(null);
  protected readonly confirmar = signal<number | null>(null);

  protected readonly visibles = computed(() => {
    const f = this.filtro();
    return this.lista().filter((s) =>
      f === 'todas' ? true : f === 'revision' ? s.estado === 'EN_REVISION' : s.estado !== 'EN_REVISION',
    );
  });
  protected readonly enRevision = computed(() => this.lista().filter((s) => s.estado === 'EN_REVISION').length);

  async ngOnInit(): Promise<void> {
    await this.cargar();
  }

  protected async cargar(): Promise<void> {
    this.error.set(null);
    try {
      this.lista.set(await this.portal.solicitudes());
    } catch (e) {
      this.error.set(e instanceof UiApiError ? e.message : 'No pudimos cargar tus solicitudes.');
    } finally {
      this.cargado.set(true);
    }
  }

  protected async cancelar(s: PortalSolicitud): Promise<void> {
    this.cancelando.set(s.id);
    try {
      await this.portal.cancelar(s.id);
      this.confirmar.set(null);
      await this.cargar();
    } catch (e) {
      this.error.set(e instanceof UiApiError ? e.message : 'No pudimos cancelarla.');
    } finally {
      this.cancelando.set(null);
    }
  }

  protected rango(s: PortalSolicitud): string {
    return rango(s.desde, s.hasta);
  }

  protected etiqueta(s: PortalSolicitud): { texto: string; tono: string } {
    return etiquetaSolicitud(s);
  }

  protected enviada(s: PortalSolicitud): string {
    return new Date(s.creadoEn).toLocaleDateString('es-MX', { day: 'numeric', month: 'short' });
  }
}
