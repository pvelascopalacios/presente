import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { AuthService } from '../../core/auth/auth.service';
import { CORREO_SOPORTE, CuentaApi, CuentaEmpresa, diasHasta, PLAN_NOMBRE } from '../../core/data/cuenta.api';
import { fechaLarga } from '../../core/ui/formato';

/**
 * Franja de "prueba gratis" arriba del contenido. Solo la ve RH (quien contrata) y solo mientras dure la prueba.
 * Si falla la consulta no se muestra nada: nunca estorba al panel.
 */
@Component({
  selector: 'app-aviso-prueba',
  templateUrl: './aviso-prueba.html',
  styleUrl: './aviso-prueba.scss',
})
export class AvisoPrueba implements OnInit {
  private readonly auth = inject(AuthService);
  private readonly api = inject(CuentaApi);

  private readonly cuenta = signal<CuentaEmpresa | null>(null);
  protected readonly cerrado = signal(false);

  protected readonly aviso = computed(() => {
    const c = this.cuenta();
    if (!c?.pruebaHasta || this.cerrado()) {
      return null;
    }
    const dias = diasHasta(c.pruebaHasta);
    if (dias < 0) {
      return null;
    }
    const plan = c.plan ? `${PLAN_NOMBRE[c.plan]}` : 'tu plan';
    const asunto = encodeURIComponent(`Contratar plan ${plan}`);
    return {
      urgente: dias <= 7,
      dias: dias === 0 ? 'hoy es el último día' : dias === 1 ? 'te queda 1 día' : `te quedan ${dias} días`,
      fin: fechaLarga(c.pruebaHasta),
      correo: `mailto:${CORREO_SOPORTE}?subject=${asunto}`,
    };
  });

  async ngOnInit(): Promise<void> {
    if (this.auth.rol() !== 'ADMIN_RH') {
      return;
    }
    try {
      this.cuenta.set(await this.api.cuenta());
    } catch {
      // Servidor anterior sin /cuenta o sin conexión: no se muestra.
    }
  }
}
