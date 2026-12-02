import { ChangeDetectionStrategy, Component, ElementRef, effect, input, output, viewChild } from '@angular/core';

/**
 * Panel que entra por la derecha sobre la pantalla (alta y edición de registros).
 * Se muestra mientras `abierto` sea true; avisa con (cerrado) al tocar fuera, la ×, o Esc.
 */
@Component({
  selector: 'app-panel-lateral',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (abierto()) {
      <div class="velo" (click)="cerrado.emit()" aria-hidden="true"></div>
      <aside #caja class="panel" role="dialog" aria-modal="true" [attr.aria-label]="titulo()" tabindex="-1"
             [style.width]="'min(' + ancho() + ', 100vw)'" (keydown.escape)="cerrado.emit()">
        <div class="cabeza">
          <h2 class="titulo">{{ titulo() }}</h2>
          <button type="button" class="cerrar" aria-label="Cerrar" (click)="cerrado.emit()">×</button>
        </div>
        <div class="cuerpo">
          <ng-content />
        </div>
      </aside>
    }
  `,
  styles: [
    `
      .velo {
        position: fixed;
        inset: 0;
        z-index: 40;
        background: rgba(11, 22, 38, 0.45);
      }
      .panel {
        position: fixed;
        top: 0;
        right: 0;
        bottom: 0;
        z-index: 41;
        background: var(--c-superficie);
        box-shadow: -20px 0 50px rgba(11, 22, 38, 0.2);
        display: flex;
        flex-direction: column;
        outline: none;
        animation: entrar 0.18s ease-out;
      }
      .cabeza {
        flex: none;
        padding: 16px 18px;
        border-bottom: 1px solid var(--c-borde);
        display: flex;
        justify-content: space-between;
        align-items: center;
        gap: 10px;
      }
      .titulo {
        margin: 0;
        font: 700 18px var(--f-titulo);
      }
      .cerrar {
        width: 36px;
        height: 36px;
        border: 0;
        border-radius: 9px;
        background: transparent;
        color: var(--c-texto-suave);
        font-size: 24px;
        line-height: 1;
        cursor: pointer;
      }
      .cerrar:hover {
        background: var(--c-superficie-2);
        color: var(--c-texto);
      }
      .cuerpo {
        flex: 1;
        min-height: 0;
        padding: 18px;
        overflow-y: auto;
      }
      @keyframes entrar {
        from { transform: translateX(24px); opacity: 0; }
        to { transform: none; opacity: 1; }
      }
      @media (prefers-reduced-motion: reduce) {
        .panel { animation: none; }
      }
    `,
  ],
})
export class PanelLateral {
  readonly titulo = input('');
  readonly abierto = input(false);
  readonly ancho = input('560px');
  readonly cerrado = output<void>();

  private readonly caja = viewChild<ElementRef<HTMLElement>>('caja');

  constructor() {
    // Lleva el foco al panel al abrirlo (lectores de pantalla y Esc).
    effect(() => {
      if (this.abierto()) {
        queueMicrotask(() => this.caja()?.nativeElement.focus());
      }
    });
  }
}
