import { Component, computed, ElementRef, inject, input, output, signal, viewChild } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { UiApiError } from '../../../core/api/api.models';
import { mensajeDe } from '../../../core/api/api-http.service';
import { PanelApi } from '../../../core/data/panel.api';
import { Checada, EmpleadoResumen } from '../../../core/models/panel.models';
import { AvisoService } from '../../../core/ui/aviso.service';

/**
 * Corrección directa (RH o contador): cambia la hora de una checada o agrega una que faltó.
 * Queda aplicada al momento. La checada original nunca se borra: queda anulada en el historial.
 */
@Component({
  selector: 'app-corregir-hora',
  imports: [ReactiveFormsModule],
  templateUrl: './corregir-hora.html',
  styleUrl: './corregir-hora.scss',
})
export class CorregirHora {
  private readonly api = inject(PanelApi);
  private readonly avisos = inject(AvisoService);

  readonly empleados = input<EmpleadoResumen[]>([]);
  readonly guardada = output<void>();

  private readonly dialogo = viewChild.required<ElementRef<HTMLDialogElement>>('dialogo');

  /** La checada que se corrige; null = agregar una que faltó. */
  protected readonly original = signal<Checada | null>(null);
  protected readonly enviando = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly titulo = computed(() => (this.original() ? 'Corregir hora' : 'Agregar checada que faltó'));

  protected readonly form = inject(FormBuilder).nonNullable.group({
    empleadoId: [0, Validators.min(1)],
    tipoChecada: ['ENTRADA' as 'ENTRADA' | 'SALIDA'],
    fechaHora: ['', Validators.required],
    motivo: ['', [Validators.required, Validators.minLength(5), Validators.maxLength(500)]],
  });

  /** Lo que cambia, para confirmarlo antes de guardar. */
  protected readonly cambio = signal<{ antes: string; despues: string } | null>(null);

  abrirCorreccion(c: Checada): void {
    this.original.set(c);
    this.form.reset({
      empleadoId: c.empleadoId,
      tipoChecada: c.tipo,
      fechaHora: `${c.fechaLocal}T${c.horaLocal.slice(0, 5)}`,
      motivo: '',
    });
    this.actualizarCambio();
    this.abrir();
  }

  abrirAlta(): void {
    this.original.set(null);
    this.form.reset({ empleadoId: 0, tipoChecada: 'ENTRADA', fechaHora: '', motivo: '' });
    this.cambio.set(null);
    this.abrir();
  }

  protected actualizarCambio(): void {
    const c = this.original();
    const v = this.form.getRawValue();
    if (!c || !v.fechaHora) {
      this.cambio.set(null);
      return;
    }
    const tipo = (t: string) => (t === 'ENTRADA' ? 'Entrada' : 'Salida');
    const [f, h] = v.fechaHora.split('T');
    this.cambio.set({
      antes: `${tipo(c.tipo)} ${c.fechaLocal} ${c.horaLocal.slice(0, 5)}`,
      despues: `${tipo(v.tipoChecada)} ${f} ${h ?? ''}`,
    });
  }

  protected cerrar(): void {
    this.dialogo().nativeElement.close();
  }

  protected async enviar(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const c = this.original();
    this.enviando.set(true);
    this.error.set(null);
    try {
      const r = await this.api.corregirDirecto({
        empleadoId: c ? c.empleadoId : v.empleadoId,
        checadaId: c?.checadaId ?? null,
        tipoChecada: v.tipoChecada,
        fechaHora: v.fechaHora.length === 16 ? `${v.fechaHora}:00` : v.fechaHora,
        motivo: v.motivo.trim(),
      });
      this.avisos.ok(mensajeDe(r, 'Hora corregida.'));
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
