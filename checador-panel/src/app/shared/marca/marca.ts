import { ChangeDetectionStrategy, Component, input } from '@angular/core';

/**
 * Marca de Presente: el cuadro con la palomita que levanta la mano y la palabra "presente".
 * Hereda el tamaño y el color de letra del contenedor (el cuadro mide 1.15 veces la letra).
 * `fondo` cambia el color del cuadro para que combine con cada portal; `soloIcono` quita la palabra.
 */
@Component({
  selector: 'app-marca',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <svg class="marca-icono" viewBox="0 0 84 84" aria-hidden="true" focusable="false">
      <rect width="84" height="84" rx="20" [attr.fill]="fondo()" />
      <circle cx="58.5" cy="25.5" r="7" fill="#fff" />
      <path d="M22.5 47.5 L36.5 61.5 L58.5 37.5" fill="none" stroke="#fff" stroke-width="8"
            stroke-linecap="round" stroke-linejoin="round" />
    </svg>
    @if (!soloIcono()) {
      <span class="marca-texto">presente</span>
    }
  `,
  styles: [
    `
      :host {
        display: inline-flex;
        align-items: center;
        gap: 0.4em;
        line-height: 1;
        vertical-align: middle;
      }
      .marca-icono {
        width: 1.15em;
        height: 1.15em;
        flex: none;
      }
      .marca-texto {
        font-weight: 700;
        letter-spacing: -0.02em;
      }
    `,
  ],
  host: { role: 'img', '[attr.aria-label]': '"Presente"' },
})
export class Marca {
  /** Color del cuadro. Verde azulado de la marca por omisión. */
  readonly fondo = input('#0f766e');
  readonly soloIcono = input(false);
}
