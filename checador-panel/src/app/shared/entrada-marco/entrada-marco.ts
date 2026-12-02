import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { ConsolaIcono } from '../../features/consola/nucleo/consola-icono';
import { Marca } from '../marca/marca';

export type TonoEntrada = 'rh' | 'consola' | 'contador';

const COLORES: Record<TonoEntrada, { fondo: string; logo: string; acento: string }> = {
  rh: { fondo: '#0b1626', logo: '#14b8a6', acento: '#5eead4' },
  consola: { fondo: '#1b1d3a', logo: '#6c63ff', acento: '#a5a0ff' },
  contador: { fondo: '#0b2530', logo: '#0d9488', acento: '#5eead4' },
};

/**
 * Pantalla de entrada en dos mitades: a la izquierda la marca del portal con una frase y sus puntos;
 * a la derecha, lo que se proyecte (el formulario). En celular la marca queda como franja arriba.
 */
@Component({
  selector: 'app-entrada-marco',
  imports: [Marca, ConsolaIcono],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="entrada" [style.--e-fondo]="colores().fondo" [style.--e-acento]="colores().acento">
      <section class="marca-lado" aria-hidden="true">
        <span class="adorno"></span>
        <div class="marca-fila">
          <app-marca [fondo]="colores().logo" />
          @if (etiqueta()) {
            <span class="etiqueta">{{ etiqueta() }}</span>
          }
        </div>
        <div class="mensaje">
          <p class="frase">{{ frase() }}</p>
          @if (puntos().length > 0) {
            <ul class="puntos">
              @for (p of puntos(); track p.texto) {
                <li><app-consola-icono [nombre]="p.icono" [tamano]="17" /> {{ p.texto }}</li>
              }
            </ul>
          }
        </div>
        <p class="pie">{{ pie() }}</p>
      </section>
      <main class="form-lado">
        <div class="contenedor">
          <ng-content />
        </div>
      </main>
    </div>
  `,
  styles: [
    `
      :host {
        display: block;
      }
      .entrada {
        min-height: 100vh;
        display: grid;
        grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
        background: var(--c-fondo);
      }
      .marca-lado {
        position: relative;
        overflow: hidden;
        padding: 40px 48px;
        background: var(--e-fondo);
        color: #f1f5f9;
        display: flex;
        flex-direction: column;
        justify-content: space-between;
        gap: 24px;
      }
      .adorno {
        position: absolute;
        right: -140px;
        bottom: -140px;
        width: 420px;
        height: 420px;
        border-radius: 50%;
        background: var(--e-acento);
        opacity: 0.12;
        pointer-events: none;
      }
      .marca-fila {
        position: relative;
        display: flex;
        align-items: center;
        gap: 10px;
        font: 700 22px var(--f-titulo);
        color: #fff;
      }
      .etiqueta {
        padding: 3px 10px;
        border-radius: 999px;
        background: rgba(255, 255, 255, 0.12);
        color: var(--e-acento);
        font: 600 12px var(--f-texto);
      }
      .mensaje {
        position: relative;
        max-width: 460px;
        display: flex;
        flex-direction: column;
        gap: 18px;
      }
      .frase {
        margin: 0;
        font: 600 30px var(--f-titulo);
        line-height: 1.2;
        color: #fff;
      }
      .puntos {
        margin: 0;
        padding: 0;
        list-style: none;
        display: flex;
        flex-direction: column;
        gap: 12px;
        font-size: 15px;
        color: #cbd5e1;
      }
      .puntos li {
        display: flex;
        align-items: center;
        gap: 10px;
      }
      .puntos app-consola-icono {
        color: var(--e-acento);
      }
      .pie {
        position: relative;
        margin: 0;
        font-size: 12px;
        color: rgba(241, 245, 249, 0.55);
      }
      .form-lado {
        padding: 32px 24px;
        display: flex;
        align-items: center;
        justify-content: center;
      }
      .contenedor {
        width: 100%;
        max-width: 420px;
      }
      @media (max-width: 860px) {
        .entrada {
          grid-template-columns: minmax(0, 1fr);
          grid-template-rows: auto 1fr;
        }
        .marca-lado {
          padding: 16px 20px;
          gap: 0;
        }
        .mensaje,
        .pie,
        .adorno {
          display: none;
        }
        .marca-fila {
          font-size: 18px;
        }
        .form-lado {
          align-items: flex-start;
          padding: 24px 16px 40px;
        }
      }
    `,
  ],
})
export class EntradaMarco {
  readonly tono = input<TonoEntrada>('rh');
  readonly etiqueta = input('');
  readonly frase = input('');
  readonly puntos = input<{ icono: string; texto: string }[]>([]);
  readonly pie = input('');

  protected colores(): { fondo: string; logo: string; acento: string } {
    return COLORES[this.tono()];
  }
}
