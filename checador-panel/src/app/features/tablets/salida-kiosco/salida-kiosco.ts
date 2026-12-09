import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { mensajeDe } from '../../../core/api/api-http.service';
import { SalidaKiosco, SalidaKioscoApi } from '../../../core/data/salida-kiosco.api';
import { AvisoService } from '../../../core/ui/aviso.service';

const FECHA = new Intl.DateTimeFormat('es-MX', { day: 'numeric', month: 'short', year: 'numeric' });

/**
 * PIN para salir del modo kiosco: en la tablet se mantiene presionado el logo 5 segundos y se escribe
 * este PIN; la app se puede ocultar 10 minutos y luego se vuelve a fijar sola.
 */
@Component({
  selector: 'app-salida-kiosco',
  templateUrl: './salida-kiosco.html',
  styleUrl: './salida-kiosco.scss',
})
export class SalidaKioscoTarjeta implements OnInit {
  private readonly api = inject(SalidaKioscoApi);
  private readonly avisos = inject(AvisoService);

  protected readonly estado = signal<SalidaKiosco | null>(null);
  protected readonly editando = signal(false);
  protected readonly pin = signal('');
  protected readonly confirmacion = signal('');
  protected readonly ocupado = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly detalle = computed(() => {
    const e = this.estado();
    if (!e?.actualizadoEn) {
      return null;
    }
    const fecha = FECHA.format(new Date(e.actualizadoEn));
    return e.actualizadoPor ? `${fecha} · ${e.actualizadoPor}` : fecha;
  });

  async ngOnInit(): Promise<void> {
    try {
      this.estado.set(await this.api.estado());
    } catch {
      this.estado.set(null);
    }
  }

  protected abrir(): void {
    this.pin.set('');
    this.confirmacion.set('');
    this.error.set(null);
    this.editando.set(true);
  }

  protected cancelar(): void {
    this.editando.set(false);
    this.error.set(null);
  }

  /** Solo números, hasta 8. */
  protected escribir(campo: 'pin' | 'confirmacion', valor: string): void {
    const limpio = valor.replace(/\D/g, '').slice(0, 8);
    (campo === 'pin' ? this.pin : this.confirmacion).set(limpio);
    this.error.set(null);
  }

  protected async guardar(): Promise<void> {
    const pin = this.pin();
    if (pin.length < 4) {
      this.error.set('El PIN debe tener de 4 a 8 números.');
      return;
    }
    if (pin !== this.confirmacion()) {
      this.error.set('Los dos PIN no coinciden.');
      return;
    }
    this.ocupado.set(true);
    try {
      const r = await this.api.guardar(pin);
      this.estado.set(r.data ?? null);
      this.editando.set(false);
      this.avisos.ok(mensajeDe(r, 'PIN guardado.'));
    } catch (err) {
      this.avisos.error(err);
    } finally {
      this.ocupado.set(false);
    }
  }

  protected async quitar(): Promise<void> {
    if (!confirm('¿Quitar el PIN? Las tablets ya no se podrán sacar del modo kiosco.')) {
      return;
    }
    this.ocupado.set(true);
    try {
      const r = await this.api.quitar();
      this.estado.set(r.data ?? null);
      this.avisos.ok(mensajeDe(r, 'PIN quitado.'));
    } catch (err) {
      this.avisos.error(err);
    } finally {
      this.ocupado.set(false);
    }
  }
}
