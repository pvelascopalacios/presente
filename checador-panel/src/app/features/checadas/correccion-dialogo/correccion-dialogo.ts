import { Component, computed, ElementRef, inject, input, output, signal, viewChild } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { UiApiError } from '../../../core/api/api.models';
import { mensajeDe } from '../../../core/api/api-http.service';
import { PanelApi } from '../../../core/data/panel.api';
import { Checada, EmpleadoResumen } from '../../../core/models/panel.models';
import { AvisoService } from '../../../core/ui/aviso.service';

/**
 * Solicitud de corrección: ALTA (una checada que faltó) o ANULACION (una checada que no debió contar).
 * Nunca modifica una checada: RH aprueba y el sistema agrega una nueva o marca la anulada.
 */
@Component({
  selector: 'app-correccion-dialogo',
  imports: [ReactiveFormsModule],
  templateUrl: './correccion-dialogo.html',
  styleUrl: './correccion-dialogo.scss',
})
export class CorreccionDialogo {
  private readonly api = inject(PanelApi);
  private readonly avisos = inject(AvisoService);

  readonly empleados = input<EmpleadoResumen[]>([]);
  readonly guardada = output<void>();
  /** Se cerró sin guardar (para que la pantalla olvide qué checada rechazada se estaba corrigiendo). */
  readonly cancelada = output<void>();

  private readonly dialogo = viewChild.required<ElementRef<HTMLDialogElement>>('dialogo');

  protected readonly anular = signal<Checada | null>(null);
  /** Cambio de hora: la checada cuya hora se pide cambiar. */
  protected readonly cambiar = signal<Checada | null>(null);
  protected readonly enviando = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly titulo = computed(() =>
    this.anular() ? 'Anular checada' : this.cambiar() ? 'Pedir cambio de hora' : 'Agregar checada que faltó',
  );

  protected readonly form = inject(FormBuilder).nonNullable.group({
    empleadoId: [0, Validators.min(1)],
    tipoChecada: ['SALIDA' as 'ENTRADA' | 'SALIDA'],
    fechaHora: ['', Validators.required],
    motivo: ['', [Validators.required, Validators.minLength(5), Validators.maxLength(500)]],
  });

  /** Abre para dar de alta una checada faltante. */
  abrirAlta(): void {
    this.anular.set(null);
    this.cambiar.set(null);
    this.form.reset({ empleadoId: 0, tipoChecada: 'SALIDA', fechaHora: '', motivo: '' });
    this.form.controls.fechaHora.setValidators(Validators.required);
    this.form.controls.fechaHora.updateValueAndValidity();
    this.abrir();
  }

  /**
   * Abre el alta ya llenada con lo que capturó la tablet (checada sin conexión que el servidor rechazó).
   * RH revisa la foto, elige entrada o salida y confirma.
   */
  abrirAltaCon(datos: { empleadoId: number | null; fechaHora: string; motivo: string }): void {
    this.anular.set(null);
    this.cambiar.set(null);
    this.form.reset({ empleadoId: datos.empleadoId ?? 0, tipoChecada: 'ENTRADA', fechaHora: datos.fechaHora, motivo: datos.motivo });
    this.form.controls.fechaHora.setValidators(Validators.required);
    this.form.controls.fechaHora.updateValueAndValidity();
    this.abrir();
  }

  /** Abre para anular una checada existente. */
  abrirAnulacion(c: Checada): void {
    this.anular.set(c);
    this.cambiar.set(null);
    this.form.reset({ empleadoId: c.empleadoId, tipoChecada: c.tipo, fechaHora: '', motivo: '' });
    this.form.controls.fechaHora.clearValidators();
    this.form.controls.fechaHora.updateValueAndValidity();
    this.abrir();
  }

  /** Pide cambiar la hora de una checada (queda pendiente de RH). */
  abrirCambio(c: Checada): void {
    this.anular.set(null);
    this.cambiar.set(c);
    this.form.reset({ empleadoId: c.empleadoId, tipoChecada: c.tipo, fechaHora: `${c.fechaLocal}T${c.horaLocal.slice(0, 5)}`, motivo: '' });
    this.form.controls.fechaHora.setValidators(Validators.required);
    this.form.controls.fechaHora.updateValueAndValidity();
    this.abrir();
  }

  protected cerrar(): void {
    this.dialogo().nativeElement.close();
    this.cancelada.emit();
  }

  protected async enviar(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const c = this.anular();
    const cambio = this.cambiar();
    this.enviando.set(true);
    this.error.set(null);
    try {
      const r = await this.api.solicitarCorreccion(
        c
          ? { empleadoId: c.empleadoId, tipo: 'ANULACION', checadaId: c.checadaId, motivo: v.motivo.trim() }
          : {
              empleadoId: cambio ? cambio.empleadoId : v.empleadoId,
              tipo: 'ALTA',
              reemplazaChecadaId: cambio?.checadaId ?? null,
              tipoChecada: v.tipoChecada,
              fechaHora: v.fechaHora.length === 16 ? `${v.fechaHora}:00` : v.fechaHora,
              motivo: v.motivo.trim(),
            },
      );
      this.avisos.ok(mensajeDe(r, 'Corrección solicitada.'));
      this.dialogo().nativeElement.close();
      this.guardada.emit();
    } catch (e) {
      this.error.set(e instanceof UiApiError ? e.message : 'No se pudo guardar la corrección.');
    } finally {
      this.enviando.set(false);
    }
  }

  protected invalido(campo: 'empleadoId' | 'fechaHora' | 'motivo'): boolean {
    const ctl = this.form.controls[campo];
    return ctl.invalid && ctl.touched;
  }

  private abrir(): void {
    this.error.set(null);
    this.dialogo().nativeElement.showModal();
  }
}
