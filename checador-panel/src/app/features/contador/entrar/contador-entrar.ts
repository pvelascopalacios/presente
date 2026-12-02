import { CampoClave } from '../../../shared/campo-clave/campo-clave';
import { EntradaMarco } from '../../../shared/entrada-marco/entrada-marco';
import { MedidorClave } from '../../../shared/medidor-clave/medidor-clave';
import { ConsolaIcono } from '../../consola/nucleo/consola-icono';
import { Component, computed, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { UiApiError } from '../../../core/api/api.models';
import { ContadorAuthService } from '../nucleo/contador-auth.service';

/** Entrada de contadores. Si entró con contraseña temporal, en la misma pantalla la cambia. */
@Component({
  selector: 'app-contador-entrar',
  imports: [ReactiveFormsModule, CampoClave, EntradaMarco, MedidorClave, ConsolaIcono],
  templateUrl: './contador-entrar.html',
  styleUrl: './contador-entrar.scss',
})
export class ContadorEntrar {
  protected readonly auth = inject(ContadorAuthService);
  private readonly router = inject(Router);
  private readonly fb = inject(FormBuilder).nonNullable;

  protected readonly form = this.fb.group({
    correo: ['', [Validators.required, Validators.email]],
    password: ['', Validators.required],
  });
  protected readonly cambio = this.fb.group({
    nueva: ['', [Validators.required, Validators.minLength(10)]],
    confirmar: ['', Validators.required],
  });

  protected readonly enviando = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly verPassword = signal(false);
  /** Contraseña con la que entró (para el cambio obligatorio, sin volver a pedirla). */
  private temporal = '';

  protected readonly pasoCambio = computed(() => this.auth.activa() && this.auth.debeCambiarPassword());

  protected readonly puntos = [
    { icono: 'empresas', texto: 'Cambia de empresa sin volver a entrar' },
    { icono: 'descargar', texto: 'La nómina de varias empresas en un .zip' },
  ];

  /** Valores del cambio como signal, para palomear las reglas mientras se escribe. */
  protected readonly valoresCambio = signal(this.cambio.getRawValue());

  protected readonly reglas = computed(() => {
    const v = this.valoresCambio();
    return [
      { texto: 'Al menos 10 caracteres', ok: v.nueva.length >= 10 },
      { texto: 'Letras y números', ok: /[a-zA-ZáéíóúñÁÉÍÓÚÑ]/.test(v.nueva) && /\d/.test(v.nueva) },
      { texto: 'Las dos coinciden', ok: v.confirmar.length > 0 && v.nueva === v.confirmar },
    ];
  });

  protected readonly cumple = computed(() => this.reglas().every((r) => r.ok));

  constructor() {
    this.cambio.valueChanges.subscribe(() => this.valoresCambio.set(this.cambio.getRawValue()));
  }

  protected async entrar(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.enviando.set(true);
    this.error.set(null);
    try {
      const { correo, password } = this.form.getRawValue();
      await this.auth.entrar(correo.trim(), password);
      this.temporal = password;
      if (!this.auth.debeCambiarPassword()) {
        await this.router.navigate(['/contador']);
      }
    } catch (e) {
      this.error.set(e instanceof UiApiError ? e.message : 'No se pudo entrar.');
    } finally {
      this.enviando.set(false);
    }
  }

  protected async cambiar(): Promise<void> {
    if (this.cambio.invalid) {
      this.cambio.markAllAsTouched();
      return;
    }
    const { nueva, confirmar } = this.cambio.getRawValue();
    if (nueva !== confirmar) {
      this.error.set('Las contraseñas no coinciden.');
      return;
    }
    if (!this.temporal) {
      // Recargó la página en este paso: vuelve a entrar con la temporal.
      await this.auth.salir();
      return;
    }
    this.enviando.set(true);
    this.error.set(null);
    try {
      await this.auth.cambiarPassword(this.temporal, nueva);
      this.temporal = '';
      await this.router.navigate(['/contador']);
    } catch (e) {
      this.error.set(e instanceof UiApiError ? e.message : 'No se pudo cambiar la contraseña.');
    } finally {
      this.enviando.set(false);
    }
  }

  protected invalido(campo: 'correo' | 'password'): boolean {
    const c = this.form.controls[campo];
    return c.invalid && c.touched;
  }

  protected invalidoCambio(campo: 'nueva' | 'confirmar'): boolean {
    const c = this.cambio.controls[campo];
    return c.invalid && c.touched;
  }
}
