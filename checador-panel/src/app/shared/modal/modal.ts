import { Component, ElementRef, input, output, viewChild } from '@angular/core';

/**
 * Ventana modal accesible (elemento <dialog> nativo: atrapa el foco y cierra con Esc).
 * Uso: <app-modal #m titulo="…"> contenido </app-modal> y m.abrir() / m.cerrar().
 */
@Component({
  selector: 'app-modal',
  template: `
    <dialog #dialogo class="modal" [attr.aria-label]="titulo()" (close)="cerrado.emit()">
      <div class="modal-cuerpo">
        <div class="modal-cabeza">
          <h2 class="tarjeta-titulo">{{ titulo() }}</h2>
          <button type="button" class="btn btn--icono" aria-label="Cerrar" (click)="cerrar()">×</button>
        </div>
        <ng-content />
      </div>
    </dialog>
  `,
  styles: `
    .modal {
      width: min(var(--ancho, 520px), calc(100vw - 32px));
      padding: 0;
      border: none;
      border-radius: var(--r-tarjeta);
      box-shadow: 0 24px 64px rgba(15, 23, 42, 0.25);
    }
    .modal::backdrop { background: rgba(11, 22, 38, 0.55); }
    .modal-cuerpo { padding: 20px 22px; display: flex; flex-direction: column; gap: 14px; }
    .modal-cabeza { display: flex; justify-content: space-between; align-items: center; gap: 10px; }
  `,
})
export class Modal {
  readonly titulo = input.required<string>();
  readonly cerrado = output<void>();
  private readonly dialogo = viewChild.required<ElementRef<HTMLDialogElement>>('dialogo');

  abrir(): void {
    const d = this.dialogo().nativeElement;
    if (!d.open) {
      d.showModal();
    }
  }

  cerrar(): void {
    this.dialogo().nativeElement.close();
  }
}
