import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { environment } from '../../../environments/environment';
import { UiApiError } from '../../core/api/api.models';
import { AuthService } from '../../core/auth/auth.service';
import { EmpresaActualService } from '../../core/empresa/empresa-actual.service';
import { iniciales } from '../../core/ui/formato';
import { CampoClave } from '../../shared/campo-clave/campo-clave';
import { EntradaMarco } from '../../shared/entrada-marco/entrada-marco';
import { ConsolaIcono } from '../consola/nucleo/consola-icono';

@Component({
  selector: 'app-login',
  imports: [ReactiveFormsModule, CampoClave, EntradaMarco, ConsolaIcono],
  templateUrl: './login.html',
  styleUrl: './login.scss',
})
export class Login implements OnInit {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  protected readonly empresaActual = inject(EmpresaActualService);

  protected readonly form = inject(FormBuilder).nonNullable.group({
    correo: ['', [Validators.required, Validators.email]],
    password: ['', Validators.required],
  });
  protected readonly enviando = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly verPassword = signal(false);
  protected readonly puntos = [
    { icono: 'huella', texto: 'Cada checada con folio y huella encadenada' },
    { icono: 'alarma', texto: 'Alertas de horas extra antes de rebasar el tope' },
    { icono: 'reporte', texto: 'Incidencias, vacaciones y reportes para nómina' },
  ];

  protected readonly estado = this.empresaActual.estado;
  protected readonly empresa = this.empresaActual.empresa;
  protected readonly host = location.host;
  protected readonly ejemplo = computed(() => {
    const base = environment.dominioBase || 'midominio.com';
    return `empresa.${base}`;
  });
  protected readonly inicialesEmpresa = computed(() => iniciales(this.empresa()?.nombre));
  protected readonly mostrarFormulario = computed(() => ['ok', 'sin-clave'].includes(this.estado()));

  async ngOnInit(): Promise<void> {
    if (EmpresaActualService.esHostConsola()) {
      await this.router.navigate(['/consola/entrar']);
      return;
    }
    if (EmpresaActualService.esHostContadores()) {
      await this.router.navigate(['/contador/entrar']);
      return;
    }
    await this.empresaActual.cargar();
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
      await this.auth.entrar(correo.trim(), password, this.empresaActual.clave());
      if (this.auth.rol() === 'EMPLEADO') {
        this.error.set('Esta cuenta es de empleado: entra desde el portal del empleado.');
        await this.auth.salir(true);
        return;
      }
      await this.router.navigate([this.auth.debeCambiarPassword() ? '/cambiar-contrasena' : '/en-vivo']);
    } catch (e) {
      this.error.set(e instanceof UiApiError ? e.message : 'No se pudo iniciar sesión.');
    } finally {
      this.enviando.set(false);
    }
  }

  protected reintentar(): Promise<void> {
    return this.empresaActual.reintentar();
  }

  protected alternarPassword(): void {
    this.verPassword.update((v) => !v);
  }

  protected invalido(campo: 'correo' | 'password'): boolean {
    const c = this.form.controls[campo];
    return c.invalid && c.touched;
  }
}
