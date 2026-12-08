import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { UiApiError } from '../../../core/api/api.models';
import { PortalInvitacion } from '../../../core/portal/portal.models';
import { PortalService } from '../../../core/portal/portal.service';
import { CampoClave } from '../../../shared/campo-clave/campo-clave';
import { EntradaMarco } from '../../../shared/entrada-marco/entrada-marco';
import { MedidorClave } from '../../../shared/medidor-clave/medidor-clave';

type Estado = 'cargando' | 'listo' | 'invalida';

/** /mi/activar?c=clave&t=token: el empleado abre la liga de WhatsApp y crea su contraseña. */
@Component({
  selector: 'app-portal-activar',
  imports: [ReactiveFormsModule, RouterLink, EntradaMarco, CampoClave, MedidorClave],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './portal-activar.html',
  styleUrl: './portal-activar.scss',
})
export class PortalActivar implements OnInit {
  private readonly portal = inject(PortalService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly fb = inject(FormBuilder);

  protected readonly puntos = [
    { icono: 'reloj', texto: 'Tus entradas, salidas y horas' },
    { icono: 'calendario', texto: 'Tu saldo de vacaciones' },
    { icono: 'enviar', texto: 'Pide permisos sin papeleo' },
  ];

  protected readonly estado = signal<Estado>('cargando');
  protected readonly motivo = signal('');
  protected readonly invitacion = signal<PortalInvitacion | null>(null);
  protected readonly enviando = signal(false);
  protected readonly error = signal<string | null>(null);
  private token = '';

  protected readonly form = this.fb.nonNullable.group({
    password: ['', [Validators.required, Validators.minLength(8)]],
    confirmar: ['', Validators.required],
  });
  protected readonly clave = signal('');
  protected readonly reglas = computed(() => {
    const v = this.clave();
    const numero = this.invitacion()?.numero ?? '';
    return {
      largo: v.length >= 8,
      mezcla: /[a-zA-Z]/.test(v) && /\d/.test(v),
      sinNumero: !numero || !v.includes(numero),
    };
  });
  protected readonly primerNombre = computed(() => (this.invitacion()?.nombre ?? '').split(' ')[0]);

  constructor() {
    this.form.controls.password.valueChanges.subscribe((v) => this.clave.set(v));
  }

  async ngOnInit(): Promise<void> {
    this.token = this.route.snapshot.queryParamMap.get('t') ?? '';
    if (!this.token) {
      this.invalida('La liga está incompleta. Ábrela tal como te llegó por WhatsApp.');
      return;
    }
    try {
      this.invitacion.set(await this.portal.verInvitacion(this.token));
      this.estado.set('listo');
    } catch (e) {
      this.invalida(e instanceof UiApiError ? e.message : 'No pudimos revisar la liga. Revisa tu internet e intenta de nuevo.');
    }
  }

  protected invalido(campo: 'password' | 'confirmar'): boolean {
    const c = this.form.controls[campo];
    return c.invalid && c.touched;
  }

  protected noCoinciden(): boolean {
    const v = this.form.getRawValue();
    return this.form.controls.confirmar.touched && !!v.confirmar && v.password !== v.confirmar;
  }

  protected async activar(): Promise<void> {
    const r = this.reglas();
    const v = this.form.getRawValue();
    if (this.form.invalid || !r.largo || !r.mezcla || !r.sinNumero || v.password !== v.confirmar) {
      this.form.markAllAsTouched();
      this.error.set(!r.largo || !r.mezcla || !r.sinNumero
        ? 'Tu contraseña no cumple todo lo de la lista.'
        : v.password !== v.confirmar ? 'Las dos contraseñas no son iguales.' : null);
      return;
    }
    this.enviando.set(true);
    this.error.set(null);
    try {
      await this.portal.activar(this.token, v.password);
      await this.router.navigate(['/mi'], { replaceUrl: true });
    } catch (e) {
      this.error.set(e instanceof UiApiError ? e.message : 'No pudimos guardar tu contraseña. Intenta de nuevo.');
    } finally {
      this.enviando.set(false);
    }
  }

  private invalida(motivo: string): void {
    this.motivo.set(motivo);
    this.estado.set('invalida');
  }
}
