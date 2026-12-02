import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

const NIVELES = ['Muy débil', 'Débil', 'Regular', 'Buena', 'Muy buena'];

/** Medidor de 4 barras para una contraseña nueva (orientativo; las reglas obligatorias van aparte). */
@Component({
  selector: 'app-medidor-clave',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="barras" aria-hidden="true">
      @for (i of [1, 2, 3, 4]; track i) {
        <span [class]="fuerza() >= i ? 'barra barra--' + tono() : 'barra'"></span>
      }
    </div>
    @if (valor()) {
      <span class="texto" aria-live="polite">{{ texto() }}</span>
    }
  `,
  styles: [
    `
      :host {
        display: flex;
        flex-direction: column;
        gap: 3px;
      }
      .barras {
        display: grid;
        grid-template-columns: repeat(4, 1fr);
        gap: 4px;
      }
      .barra {
        height: 4px;
        border-radius: 2px;
        background: var(--c-borde);
        transition: background 0.15s;
      }
      .barra--error { background: #dc2626; }
      .barra--aviso { background: #d97706; }
      .barra--ok { background: #16a34a; }
      .texto {
        color: var(--c-texto-suave);
        font-size: 12px;
      }
    `,
  ],
})
export class MedidorClave {
  readonly valor = input('');

  protected readonly fuerza = computed(() => {
    const v = this.valor();
    if (!v) {
      return 0;
    }
    const tipos = [/[a-záéíóúñ]/, /[A-ZÁÉÍÓÚÑ]/, /\d/, /[^\wáéíóúñÁÉÍÓÚÑ]/].filter((r) => r.test(v)).length;
    let n = v.length >= 8 ? 1 : 0;
    if (v.length >= 10) {
      n++;
    }
    if (v.length >= 14) {
      n++;
    }
    if (tipos >= 3) {
      n++;
    }
    if (new Set(v).size < 5) {
      n = Math.min(n, 1);
    }
    return Math.min(n, 4);
  });

  protected readonly texto = computed(() => NIVELES[this.fuerza()]);
  protected readonly tono = computed(() => ['error', 'error', 'aviso', 'ok', 'ok'][this.fuerza()]);
}
