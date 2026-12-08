import { ChangeDetectionStrategy, Component } from '@angular/core';

/** Usuario con permisos al que RH aún no le dio ninguno que abra una pantalla. */
@Component({
  selector: 'app-sin-permisos',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="tarjeta" style="max-width: 520px; margin: 40px auto; text-align: center; padding: 28px">
      <h1 class="pagina-titulo" style="margin: 0 0 8px">Aún no tienes pantallas</h1>
      <p class="secundario" style="margin: 0">El administrador de tu empresa todavía no te da permisos. Pídele que los revise en Usuarios del panel.</p>
    </section>
  `,
})
export class SinPermisosPagina {}
