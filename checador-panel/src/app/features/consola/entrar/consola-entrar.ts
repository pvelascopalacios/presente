import { CampoClave } from '../../../shared/campo-clave/campo-clave';
import { EntradaMarco } from '../../../shared/entrada-marco/entrada-marco';
import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { UiApiError } from '../../../core/api/api.models';
import { ConsolaAuthService } from '../nucleo/consola-auth.service';

@Component({
  selector: 'app-consola-entrar',
  imports: [ReactiveFormsModule, CampoClave, EntradaMarco],
  templateUrl: './consola-entrar.html',
  styleUrl: './consola-entrar.scss',
})
export class ConsolaEntrar {
  private readonly auth = inject(ConsolaAuthService);
  private readonly router = inject(Router);

  protected readonly form = inject(FormBuilder).nonNullable.group({
    correo: ['', [Validators.required, Validators.email]],
    password: ['', Validators.required],
  });
  protected readonly enviando = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly verPassword = signal(false);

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
      await this.router.navigate(['/consola/empresas']);
    } catch (e) {
      this.error.set(e instanceof UiApiError ? e.message : 'No se pudo entrar a la consola.');
    } finally {
      this.enviando.set(false);
    }
  }

  protected invalido(campo: 'correo' | 'password'): boolean {
    const c = this.form.controls[campo];
    return c.invalid && c.touched;
  }
}
