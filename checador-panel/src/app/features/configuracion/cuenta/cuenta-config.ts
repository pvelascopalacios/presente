import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { mensajeDe } from '../../../core/api/api-http.service';
import { CORREO_SOPORTE, CuentaApi, CuentaEmpresa, diasHasta, PLAN_NOMBRE } from '../../../core/data/cuenta.api';
import { AvisoService } from '../../../core/ui/aviso.service';
import { fechaLarga } from '../../../core/ui/formato';

const PESOS = new Intl.NumberFormat('es-MX', { style: 'currency', currency: 'MXN', maximumFractionDigits: 0 });

/**
 * Configuración → Plan e inicio de operación.
 * Desde el inicio de operación se cuentan faltas, retardos y horas; antes (instalación y pruebas) solo se guardan
 * las checadas. Al cambiar la fecha, el servidor recalcula las jornadas afectadas.
 */
@Component({
  selector: 'app-cuenta-config',
  imports: [FormsModule],
  templateUrl: './cuenta-config.html',
  styleUrls: ['../prueba-vida/prueba-vida.scss', './cuenta-config.scss'],
})
export class CuentaConfig implements OnInit {
  private readonly api = inject(CuentaApi);
  private readonly avisos = inject(AvisoService);

  protected readonly correo = CORREO_SOPORTE;
  protected readonly datos = signal<CuentaEmpresa | null>(null);
  protected readonly fecha = signal('');
  protected readonly guardando = signal(false);

  protected readonly cambiada = computed(() => (this.fecha() || null) !== (this.datos()?.inicioOperacion ?? null));

  protected readonly plan = computed(() => {
    const d = this.datos();
    if (!d) {
      return null;
    }
    const prueba = d.pruebaHasta && diasHasta(d.pruebaHasta) >= 0 ? fechaLarga(d.pruebaHasta) : null;
    return {
      nombre: d.plan ? PLAN_NOMBRE[d.plan] : 'Sin plan',
      precio: d.mensualidad != null && d.plan ? `${PESOS.format(d.mensualidad)} al mes + IVA` : '',
      prueba,
      cobro: d.proximoCobro ? fechaLarga(d.proximoCobro) : null,
    };
  });

  async ngOnInit(): Promise<void> {
    try {
      const d = await this.api.cuenta();
      this.datos.set(d);
      this.fecha.set(d.inicioOperacion ?? '');
    } catch (e) {
      this.avisos.error(e);
    }
  }

  protected async guardar(): Promise<void> {
    if (!this.cambiada() || this.guardando()) {
      return;
    }
    this.guardando.set(true);
    try {
      const r = await this.api.cambiarInicio(this.fecha() || null);
      this.datos.set(r.data!);
      this.fecha.set(r.data!.inicioOperacion ?? '');
      this.avisos.ok(mensajeDe(r, 'Guardado.'));
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.guardando.set(false);
    }
  }

  protected quitar(): void {
    this.fecha.set('');
  }
}
