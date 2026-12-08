import { Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { UiApiError } from '../../../core/api/api.models';
import { AvisoService } from '../../../core/ui/aviso.service';
import { ConsolaAuthService } from '../nucleo/consola-auth.service';
import { ConsolaIcono } from '../nucleo/consola-icono';
import { ConsolaTemaService } from '../nucleo/consola-tema.service';
import { RolConsola, ROL_TEXTO } from '../nucleo/consola.models';

/** Lo que permite cada rol (misma regla que ConsolaPermisos en la API). */
const PERMISOS_ROL: Record<RolConsola, string[]> = {
  DUENO: ['Ver empresas', 'Alta de empresas', 'Pagos y planes', 'Equipos', 'Suspender', 'Acceso del titular', 'Contadoras', 'Usuarios'],
  COBRANZA: ['Ver empresas', 'Pagos y planes', 'Equipos rentados o propios', 'Suspender'],
  SOPORTE: ['Ver empresas', 'Acceso del titular', 'Contadoras'],
  VENTAS: ['Ver empresas', 'Alta de empresas'],
};

const TONO_ROL: Record<RolConsola, string> = { DUENO: 'lila', COBRANZA: 'aviso', SOPORTE: 'info', VENTAS: 'ok' };

const NIVELES = ['Muy débil', 'Débil', 'Regular', 'Buena', 'Muy buena'];

/** Mi cuenta: perfil, cambio de contraseña con medidor, modo oscuro y cerrar sesión. */
@Component({
  selector: 'app-consola-cuenta',
  imports: [ReactiveFormsModule, ConsolaIcono],
  templateUrl: './consola-cuenta.html',
  styleUrl: './consola-cuenta.scss',
})
export class ConsolaCuenta {
  protected readonly auth = inject(ConsolaAuthService);
  protected readonly tema = inject(ConsolaTemaService);
  private readonly avisos = inject(AvisoService);
  private readonly router = inject(Router);

  protected readonly admin = computed(() => this.auth.admin());
  protected readonly rolTexto = computed(() => {
    const r = this.admin()?.rol;
    return r ? ROL_TEXTO[r] : '';
  });
  protected readonly tono = computed(() => {
    const r = this.admin()?.rol;
    return r ? TONO_ROL[r] : 'neutro';
  });
  protected readonly permisos = computed(() => {
    const r = this.admin()?.rol;
    return r ? PERMISOS_ROL[r] : [];
  });
  protected readonly iniciales = computed(() => {
    const p = (this.admin()?.nombre ?? '').trim().split(/\s+/).filter(Boolean);
    return ((p[0]?.[0] ?? '') + (p.length > 1 ? p[p.length - 1][0] : '')).toUpperCase() || '?';
  });

  protected readonly form = inject(FormBuilder).nonNullable.group({
    actual: ['', Validators.required],
    nueva: ['', [Validators.required, Validators.minLength(12)]],
    repetir: ['', Validators.required],
  });
  private readonly valores = toSignal(this.form.valueChanges, { initialValue: this.form.getRawValue() });

  protected readonly ver = signal({ actual: false, nueva: false, repetir: false });
  protected readonly enviando = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly reglas = computed(() => {
    const v = this.valores();
    const nueva = v.nueva ?? '';
    const tipos = [/[a-záéíóúñ]/, /[A-ZÁÉÍÓÚÑ]/, /\d/, /[^\wáéíóúñÁÉÍÓÚÑ]/].filter((r) => r.test(nueva)).length;
    return {
      largo: nueva.length >= 12,
      distinta: !!nueva && nueva !== (v.actual ?? ''),
      coinciden: !!nueva && nueva === (v.repetir ?? ''),
      mezcla: tipos >= 3,
      tipos,
    };
  });

  /** 0 a 4 (barras llenas). */
  protected readonly fuerza = computed(() => {
    const nueva = this.valores().nueva ?? '';
    if (!nueva) {
      return 0;
    }
    const r = this.reglas();
    let n = nueva.length >= 8 ? 1 : 0;
    if (nueva.length >= 12) {
      n++;
    }
    if (nueva.length >= 16) {
      n++;
    }
    if (r.tipos >= 3) {
      n++;
    }
    if (new Set(nueva).size < 5) {
      n = Math.min(n, 1);
    }
    return Math.min(n, 4);
  });

  protected readonly fuerzaTexto = computed(() => (this.valores().nueva ? NIVELES[this.fuerza()] : ''));
  protected readonly fuerzaTono = computed(() => ['error', 'error', 'aviso', 'ok', 'ok'][this.fuerza()]);

  protected readonly listo = computed(() => {
    const r = this.reglas();
    return !!this.valores().actual && r.largo && r.distinta && r.coinciden;
  });

  protected alternarVer(c: 'actual' | 'nueva' | 'repetir'): void {
    this.ver.set({ ...this.ver(), [c]: !this.ver()[c] });
  }

  protected async guardar(): Promise<void> {
    if (!this.listo()) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    this.enviando.set(true);
    this.error.set(null);
    try {
      const temporal = this.auth.debeCambiarPassword();
      this.avisos.ok(await this.auth.cambiarPassword(v.actual, v.nueva));
      this.form.reset();
      this.ver.set({ actual: false, nueva: false, repetir: false });
      if (temporal) {
        await this.router.navigate(['/consola']);
      }
    } catch (e) {
      this.error.set(e instanceof UiApiError ? e.message : 'No se pudo cambiar la contraseña.');
    } finally {
      this.enviando.set(false);
    }
  }

  protected async salir(): Promise<void> {
    await this.auth.salir();
  }
}
