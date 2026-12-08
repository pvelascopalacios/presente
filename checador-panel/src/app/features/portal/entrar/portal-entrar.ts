import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { UiApiError } from '../../../core/api/api.models';
import { PortalService } from '../../../core/portal/portal.service';
import { CampoClave } from '../../../shared/campo-clave/campo-clave';
import { EntradaMarco } from '../../../shared/entrada-marco/entrada-marco';

/** /mi/entrar: el empleado entra con su número y la contraseña que creó al activar su acceso. */
@Component({
  selector: 'app-portal-entrar',
  imports: [ReactiveFormsModule, EntradaMarco, CampoClave],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './portal-entrar.html',
  styleUrl: './portal-entrar.scss',
})
export class PortalEntrar {
  private readonly portal = inject(PortalService);
  private readonly router = inject(Router);
  private readonly fb = inject(FormBuilder);

  protected readonly puntos = [
    { icono: 'reloj', texto: 'Tus entradas, salidas y horas' },
    { icono: 'calendario', texto: 'Tu saldo de vacaciones' },
    { icono: 'enviar', texto: 'Pide permisos sin papeleo' },
  ];

  protected readonly form = this.fb.nonNullable.group({
    numero: ['', [Validators.required, Validators.maxLength(8)]],
    password: ['', Validators.required],
  });
  protected readonly enviando = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly sinClave = !this.portal.clave();

  protected invalido(campo: 'numero' | 'password'): boolean {
    const c = this.form.controls[campo];
    return c.invalid && c.touched;
  }

  protected async entrar(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.enviando.set(true);
    this.error.set(null);
    try {
      const v = this.form.getRawValue();
      await this.portal.entrar(v.numero.trim(), v.password);
      await this.router.navigate(['/mi']);
    } catch (e) {
      this.error.set(e instanceof UiApiError ? e.message : 'No pudimos entrar. Intenta de nuevo.');
    } finally {
      this.enviando.set(false);
    }
  }
}
