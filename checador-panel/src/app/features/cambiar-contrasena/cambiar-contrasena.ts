import { Marca } from '../../shared/marca/marca';
import { CampoClave } from '../../shared/campo-clave/campo-clave';
import { MedidorClave } from '../../shared/medidor-clave/medidor-clave';
import { ConsolaIcono } from '../consola/nucleo/consola-icono';
import { Component, computed, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { UiApiError } from '../../core/api/api.models';
import { AuthService } from '../../core/auth/auth.service';
import { AvisoService } from '../../core/ui/aviso.service';

/**
 * Cambio de contraseña propia. Si el usuario entró con una contraseña temporal es obligatorio
 * (el resto del panel queda bloqueado hasta hacerlo); si no, se llega desde "Cambiar mi contraseña".
 */
@Component({
  selector: 'app-cambiar-contrasena',
  imports: [Marca, ReactiveFormsModule, RouterLink, CampoClave, MedidorClave, ConsolaIcono],
  templateUrl: './cambiar-contrasena.html',
  styleUrl: './cambiar-contrasena.scss',
})
export class CambiarContrasena {
  protected readonly auth = inject(AuthService);
  private readonly avisos = inject(AvisoService);
  private readonly router = inject(Router);

  protected readonly obligatorio = this.auth.debeCambiarPassword;
  protected readonly enviando = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly verPassword = signal(false);

  protected readonly form = inject(FormBuilder).nonNullable.group({
    actual: ['', Validators.required],
    nueva: ['', [Validators.required, Validators.minLength(10)]],
    confirmar: ['', Validators.required],
  });

  /** Valores como signal para revisar las reglas mientras se escribe. */
  protected readonly valores = signal(this.form.getRawValue());

  protected readonly reglas = computed(() => {
    const v = this.valores();
    const local = (this.auth.usuario()?.correo ?? '').split('@')[0].toLowerCase();
    return [
      { texto: 'Al menos 10 caracteres', ok: v.nueva.length >= 10 },
      { texto: 'Distinta de la actual', ok: v.nueva.length > 0 && v.nueva !== v.actual },
      { texto: 'Sin tu correo', ok: v.nueva.length > 0 && (local.length < 4 || !v.nueva.toLowerCase().includes(local)) },
      { texto: 'Las dos coinciden', ok: v.confirmar.length > 0 && v.nueva === v.confirmar },
    ];
  });

  protected readonly cumple = computed(() => this.reglas().every((r) => r.ok));

  constructor() {
    this.form.valueChanges.subscribe(() => this.valores.set(this.form.getRawValue()));
  }

  protected alternarPassword(): void {
    this.verPassword.update((v) => !v);
  }

  protected invalido(campo: 'actual' | 'nueva' | 'confirmar'): boolean {
    const c = this.form.controls[campo];
    return c.invalid && c.touched;
  }

  protected async guardar(): Promise<void> {
    if (this.form.invalid || !this.cumple()) {
      this.form.markAllAsTouched();
      return;
    }
    const { actual, nueva } = this.form.getRawValue();
    this.enviando.set(true);
    this.error.set(null);
    try {
      const mensaje = await this.auth.cambiarPassword(actual, nueva);
      this.avisos.ok(mensaje);
      await this.router.navigate(['/en-vivo']);
    } catch (e) {
      this.error.set(e instanceof UiApiError ? e.message : 'No se pudo cambiar la contraseña.');
    } finally {
      this.enviando.set(false);
    }
  }

  protected salir(): void {
    void this.auth.salir();
  }
}
