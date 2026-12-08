import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

/**
 * Íconos de línea de la consola, dibujados en SVG (sin librería: no suman peso ni dependencias).
 * Trazo de 24×24 que hereda el color del texto.
 */
const TRAZOS: Record<string, string[]> = {
  empresas: ['M3 21h18', 'M5 21V7l7-4 7 4v14', 'M9 21v-4h6v4', 'M9 10h.01', 'M15 10h.01', 'M9 14h.01', 'M15 14h.01'],
  nueva: ['M12 8v8', 'M8 12h8', 'M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z'],
  contadores: ['M6 3h12a1 1 0 0 1 1 1v16a1 1 0 0 1-1 1H6a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1z', 'M8 7h8', 'M8 11h.01', 'M12 11h.01', 'M16 11h.01', 'M8 15h.01', 'M12 15h.01', 'M16 15h.01', 'M8 18h8'],
  equipo: ['M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8z', 'M3 21v-1a6 6 0 0 1 12 0v1', 'M16 3.1a4 4 0 0 1 0 7.8', 'M21 21v-1a6 6 0 0 0-4-5.6'],
  actividad: ['M3 12a9 9 0 1 0 3-6.7', 'M3 4v5h5', 'M12 7v5l3 3'],
  cuenta: ['M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8z', 'M5 21a7 7 0 0 1 14 0', 'M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z'],
  salir: ['M15 4h3a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-3', 'M10 17l-5-5 5-5', 'M5 12h11'],
  buscar: ['M11 18a7 7 0 1 0 0-14 7 7 0 0 0 0 14z', 'M20 20l-4-4'],
  luna: ['M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5z'],
  sol: ['M12 16a4 4 0 1 0 0-8 4 4 0 0 0 0 8z', 'M12 2v2', 'M12 20v2', 'M4.9 4.9l1.4 1.4', 'M17.7 17.7l1.4 1.4', 'M2 12h2', 'M20 12h2', 'M4.9 19.1l1.4-1.4', 'M17.7 6.3l1.4-1.4'],
  menu: ['M4 6h16', 'M4 12h16', 'M4 18h16'],
  cerrar: ['M6 6l12 12', 'M18 6L6 18'],
  arriba: ['M6 15l6-6 6 6'],
  izquierda: ['M15 6l-6 6 6 6'],
  descargar: ['M12 3v12', 'M7 10l5 5 5-5', 'M5 21h14'],
  subir: ['M12 15V3', 'M7 8l5-5 5 5', 'M4 15v4a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-4'],
  gafete: ['M5 4h14a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z', 'M7 7h4v4H7z', 'M13 7h4', 'M13 10h2', 'M7 14h4', 'M7 17h2', 'M14 14h3v3h-3z'],
  tabla: ['M4 4h16v16H4z', 'M4 9.5h16', 'M4 15h16', 'M10 4v16'],
  casa: ['M3 11l9-7 9 7', 'M5 10v10h14V10', 'M10 20v-6h4v6'],
  enviar: ['M21 3L10 14', 'M21 3l-7 18-4-7-7-4z'],
  lista: ['M9 6h11', 'M9 12h11', 'M9 18h11', 'M4.5 6h.01', 'M4.5 12h.01', 'M4.5 18h.01'],
  mensaje: ['M4 5h16v11H9l-5 4z', 'M8 9h8', 'M8 12h5'],
  alerta: ['M12 3l10 18H2z', 'M12 10v4', 'M12 17.5h.01'],
  abajo: ['M6 9l6 6 6-6'],
  ojo: ['M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12z', 'M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z'],
  ojoNo: ['M3 3l18 18', 'M10.6 5.1A10 10 0 0 1 12 5c6.5 0 10 7 10 7a17 17 0 0 1-3.2 4.1', 'M6.6 6.6C3.8 8.4 2 12 2 12s3.5 7 10 7a9.7 9.7 0 0 0 5.4-1.6', 'M9.9 9.9a3 3 0 0 0 4.2 4.2'],
  palomita: ['M5 12.5l4.5 4.5L19 7.5'],
  circulo: ['M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16z'],
  candado: ['M6 11h12a1 1 0 0 1 1 1v8a1 1 0 0 1-1 1H6a1 1 0 0 1-1-1v-8a1 1 0 0 1 1-1z', 'M8 11V8a4 4 0 0 1 8 0v3'],
  vivo: ['M3 12h4l3-8 4 16 3-8h4'],
  huella: ['M12 11v3a8 8 0 0 1-1.5 4.7', 'M8.5 7.5A5 5 0 0 1 17 11v1.5a12 12 0 0 1-.8 4.3', 'M7 11a5 5 0 0 1 .3-1.7', 'M7 14.5a12 12 0 0 1-1 3.5', 'M5 6.3A9 9 0 0 1 21 11v1', 'M3 11a9 9 0 0 1 .5-3', 'M9 11a3 3 0 0 1 6 0v1a15 15 0 0 1-1.6 6.8'],
  alarma: ['M12 21a8 8 0 1 0 0-16 8 8 0 0 0 0 16z', 'M12 9v4l2 2', 'M5 3L2 6', 'M19 3l3 3'],
  calendario: ['M5 5h14a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z', 'M4 10h16', 'M8 3v4', 'M16 3v4', 'M9 15l2 2 4-4'],
  reloj: ['M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18z', 'M12 7v5l3 2'],
  reporte: ['M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8z', 'M14 3v5h5', 'M9 13h6', 'M9 17h6', 'M12 13v4'],
  ajustes: ['M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z', 'M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z'],
  escudo: ['M12 3l8 3v6c0 4.5-3.4 8.2-8 9-4.6-.8-8-4.5-8-9V6z', 'M12 11a2 2 0 1 0 0-4 2 2 0 0 0 0 4z', 'M8.5 15.5a4 4 0 0 1 7 0'],
  contraer: ['M4 4h16v16H4z', 'M9 4v16', 'M15 10l-2 2 2 2'],
  expandir: ['M4 4h16v16H4z', 'M9 4v16', 'M13 10l2 2-2 2'],
  selector: ['M8 9l4-4 4 4', 'M8 15l4 4 4-4'],
  persona: ['M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8z', 'M5 21a7 7 0 0 1 14 0'],
  celular: ['M8 2h8a2 2 0 0 1 2 2v16a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2z', 'M11 18h2'],
  derecha: ['M9 6l6 6-6 6'],
  pago: ['M3 7a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z', 'M3 10h18', 'M7 15h3'],
  llave: ['M15 7a4 4 0 1 1-3.9 4.9L4 19v2h3v-2h2v-2h2l1.1-1.1A4 4 0 0 1 15 7z', 'M16 10h.01'],
  tableta: ['M6 3h12a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z', 'M11 18h2'],
  pausa: ['M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z', 'M10 9v6', 'M14 9v6'],
  reanudar: ['M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z', 'M10 8.5v7l5.5-3.5z'],
  usuarioMas: ['M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8z', 'M3 21v-1a6 6 0 0 1 12 0v1', 'M19 8v6', 'M16 11h6'],
  corona: ['M4 18h16', 'M4 18 3 8l5 4 4-7 4 7 5-4-1 10'],
  grafica: ['M3 3v18h18', 'M7 15l4-4 3 3 6-6', 'M16 8h4v4'],
  plan: ['M4 20V10', 'M10 20V4', 'M16 20v-7', 'M22 20H2'],
  recargar: ['M20 11a8 8 0 1 0-2.3 5.7', 'M20 4v7h-7'],
  enter: ['M9 10l-4 4 4 4', 'M5 14h11a3 3 0 0 0 3-3V5'],
};

@Component({
  selector: 'app-consola-icono',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <svg [attr.width]="tamano()" [attr.height]="tamano()" viewBox="0 0 24 24" fill="none" stroke="currentColor"
         stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true" focusable="false">
      @for (d of trazos(); track $index) {
        <path [attr.d]="d"></path>
      }
    </svg>
  `,
  styles: [':host { display: inline-flex; flex: none; line-height: 0; }'],
})
export class ConsolaIcono {
  readonly nombre = input.required<string>();
  readonly tamano = input(18);
  protected readonly trazos = computed(() => TRAZOS[this.nombre()] ?? []);
}
