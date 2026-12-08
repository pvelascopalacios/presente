import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { PortalService } from '../../../core/portal/portal.service';
import { ConsolaIcono } from '../../consola/nucleo/consola-icono';
import { Marca } from '../../../shared/marca/marca';

/** Marco del portal: barra arriba en computadora y barra de pestañas abajo en celular. */
@Component({
  selector: 'app-portal-layout',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, ConsolaIcono, Marca],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './portal-layout.html',
  styleUrl: './portal-layout.scss',
})
export class PortalLayout {
  private readonly portal = inject(PortalService);

  protected readonly empleado = this.portal.empleado;
  protected readonly iniciales = computed(() =>
    (this.empleado()?.nombre ?? '')
      .split(' ')
      .filter((p) => p.length > 0)
      .slice(0, 2)
      .map((p) => p.charAt(0).toUpperCase())
      .join(''),
  );

  protected readonly secciones = [
    { ruta: 'inicio', texto: 'Inicio', icono: 'casa' },
    { ruta: 'dias', texto: 'Mis días', icono: 'reloj' },
    { ruta: 'vacaciones', texto: 'Vacaciones', icono: 'calendario' },
    { ruta: 'solicitudes', texto: 'Solicitudes', icono: 'lista' },
  ];

  protected salir(): void {
    this.portal.salir(true);
  }
}
