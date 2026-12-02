import { Component, inject } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';

/** Pantallas aprobadas que se entregan en las siguientes partes del panel. */
@Component({
  selector: 'app-proximamente',
  imports: [RouterLink],
  template: `
    <div class="pagina-encabezado">
      <div>
        <div class="pagina-ceja">Siguiente entrega del panel</div>
        <h1 class="pagina-titulo">{{ titulo }}</h1>
      </div>
    </div>
    <section class="tarjeta aviso">
      <p>Esta pantalla ya tiene su diseño aprobado y su API lista; se agrega en la siguiente entrega.</p>
      <p>Mientras tanto puedes usarla desde la colección de Postman.</p>
      <a routerLink="/en-vivo">Volver al panel en vivo</a>
    </section>
  `,
  styles: `
    .aviso { margin-top: 20px; max-width: 640px; }
    p { margin: 0 0 10px; color: var(--c-texto-2); }
  `,
})
export class Proximamente {
  protected readonly titulo = (inject(ActivatedRoute).snapshot.data['titulo'] as string) ?? 'Próximamente';
}
