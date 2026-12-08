import { AbstractControl, ValidationErrors } from '@angular/forms';
import { FiscalApi } from '../../../core/data/fiscal.api';
import { nssValido } from '../../../core/models/fiscal.models';
import { Component, computed, inject, input, OnInit, output, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { mensajeDe } from '../../../core/api/api-http.service';
import { UiApiError } from '../../../core/api/api.models';
import { EmpleadoApi } from '../../../core/data/empleado.api';
import { PanelApi } from '../../../core/data/panel.api';
import { Area, Empleado, EmpleadoRequest, MetodoChecada, Puesto } from '../../../core/models/empleado.models';
import { Sucursal } from '../../../core/models/panel.models';
import { AvisoService } from '../../../core/ui/aviso.service';
import { hoyIso } from '../../../core/ui/formato';

type CampoEmpleado =
  | 'numeroEmpleado'
  | 'nombre'
  | 'apellidoPaterno'
  | 'correo'
  | 'telefono'
  | 'fechaIngreso'
  | 'sucursalId'
  | 'pin'
  | 'nss'
  | 'curp'
  | 'rfc';

/** Formulario de alta y edición de empleado (va dentro de una ventana modal). */
@Component({
  selector: 'app-empleado-form',
  imports: [ReactiveFormsModule],
  templateUrl: './empleado-form.html',
  styleUrl: './empleado-form.scss',
})
export class EmpleadoForm implements OnInit {
  private readonly api = inject(EmpleadoApi);
  private readonly panelApi = inject(PanelApi);
  private readonly avisos = inject(AvisoService);
  private readonly fiscalApi = inject(FiscalApi);

  /** null = alta. */
  readonly empleado = input<Empleado | null>(null);
  readonly guardado = output<Empleado>();
  readonly cancelado = output<void>();

  protected readonly sucursales = signal<Sucursal[]>([]);
  protected readonly areas = signal<Area[]>([]);
  protected readonly puestos = signal<Puesto[]>([]);
  protected readonly jefes = signal<Empleado[]>([]);
  protected readonly enviando = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly erroresCampo = signal<Record<string, string>>({});
  protected readonly esAlta = computed(() => this.empleado() === null);
  protected readonly hoy = hoyIso();

  protected readonly form = inject(FormBuilder).nonNullable.group({
    numeroEmpleado: ['', [Validators.required, Validators.pattern(/^[0-9]{1,8}$/)]],
    nombre: ['', [Validators.required, Validators.maxLength(80)]],
    apellidoPaterno: ['', [Validators.required, Validators.maxLength(80)]],
    apellidoMaterno: [''],
    correo: ['', Validators.email],
    telefono: ['', Validators.pattern(/^$|^[0-9 +()-]{7,20}$/)],
    fechaIngreso: [hoyIso(), Validators.required],
    sucursalId: [0, Validators.min(1)],
    areaId: [0],
    puestoId: [0],
    jefeId: [0],
    metodoChecada: ['FACIAL' as MetodoChecada],
    pin: ['', Validators.pattern(/^[0-9]{4,6}$/)],
    registroPatronalId: [0],
    nss: ['', nssValidator],
    curp: ['', Validators.pattern(/^$|^[A-Za-z][AEIOUXaeioux][A-Za-z]{2}\d{6}[HMXhmx][A-Za-z]{5}[A-Za-z0-9]\d$/)],
    rfc: ['', Validators.pattern(/^$|^[A-Za-zÑñ&]{4}\d{6}[A-Za-z0-9]{3}$/)],
  });

  /** Registros patronales activos y el que toma de su sucursal. */
  protected readonly registros = signal<{ id: number; clave: string; razon: string }[]>([]);
  private readonly sucursalElegida = signal(0);
  protected readonly registroDeSucursal = computed(() => {
    const s = this.sucursales().find((x) => x.sucursalId === this.sucursalElegida());
    const r = s?.registroPatronalId ? this.registros().find((x) => x.id === s.registroPatronalId) : null;
    return r ? `${r.clave} · ${r.razon}` : null;
  });

  ngOnInit(): void {
    const e = this.empleado();
    if (e) {
      this.form.patchValue({
        numeroEmpleado: e.numeroEmpleado,
        nombre: e.nombre,
        apellidoPaterno: e.apellidoPaterno,
        apellidoMaterno: e.apellidoMaterno ?? '',
        correo: e.correo ?? '',
        telefono: e.telefono ?? '',
        fechaIngreso: e.fechaIngreso,
        sucursalId: e.sucursalId,
        areaId: e.areaId ?? 0,
        puestoId: e.puestoId ?? 0,
        jefeId: e.jefeId ?? 0,
        metodoChecada: e.metodoChecada,
        registroPatronalId: e.registroPatronalId ?? 0,
        nss: e.nss ?? '',
        curp: e.curp ?? '',
        rfc: e.rfc ?? '',
      });
    } else {
      this.form.controls.pin.addValidators(Validators.required);
    }
    this.sucursalElegida.set(this.form.controls.sucursalId.value);
    this.form.controls.sucursalId.valueChanges.subscribe((v) => this.sucursalElegida.set(Number(v)));
    void this.cargarCatalogos();
  }

  protected async guardar(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const datos: EmpleadoRequest = {
      numeroEmpleado: v.numeroEmpleado.trim(),
      nombre: v.nombre.trim(),
      apellidoPaterno: v.apellidoPaterno.trim(),
      apellidoMaterno: v.apellidoMaterno.trim() || null,
      correo: v.correo.trim() || null,
      telefono: v.telefono.trim() || null,
      fechaIngreso: v.fechaIngreso,
      sucursalId: v.sucursalId,
      areaId: v.areaId || null,
      puestoId: v.puestoId || null,
      jefeId: v.jefeId || null,
      metodoChecada: v.metodoChecada,
      registroPatronalId: Number(v.registroPatronalId) || null,
      nss: v.nss.replace(/[\s-]/g, '') || null,
      curp: v.curp.trim().toUpperCase() || null,
      rfc: v.rfc.trim().toUpperCase() || null,
    };
    this.enviando.set(true);
    this.error.set(null);
    this.erroresCampo.set({});
    try {
      const e = this.empleado();
      const r = e ? await this.api.actualizar(e.empleadoId, datos) : await this.api.crear(datos, v.pin);
      this.avisos.ok(mensajeDe(r, e ? 'Empleado actualizado.' : 'Empleado dado de alta.'));
      this.guardado.emit(r.data!);
    } catch (err) {
      if (err instanceof UiApiError) {
        this.error.set(err.message);
        this.erroresCampo.set(err.fieldErrors);
      } else {
        this.error.set('No se pudo guardar.');
      }
    } finally {
      this.enviando.set(false);
    }
  }

  /** Error de validación local o del servidor (los del servidor vienen como "empleado.nombre" en el alta). */
  protected errorDe(campo: CampoEmpleado): string | null {
    const ctl = this.form.controls[campo];
    const srv = this.erroresCampo()[campo] ?? this.erroresCampo()['empleado.' + campo];
    if (srv) {
      return srv;
    }
    if (!ctl.invalid || !ctl.touched) {
      return null;
    }
    return MENSAJES[campo] ?? 'Revisa este dato.';
  }

  private async cargarCatalogos(): Promise<void> {
    try {
      const [s, a, p, j] = await Promise.all([
        this.panelApi.sucursales(),
        this.api.areas(),
        this.api.puestos(),
        this.api.buscar(undefined, true),
      ]);
      this.sucursales.set(s.filter((x) => x.activo));
      this.areas.set(a.filter((x) => x.activo));
      this.puestos.set(p.filter((x) => x.activo));
      const yo = this.empleado()?.empleadoId;
      this.jefes.set(j.filter((x) => x.empleadoId !== yo));
      if (!this.empleado() && s.length === 1) {
        this.form.patchValue({ sucursalId: s[0].sucursalId });
      }
      const fis = await this.fiscalApi.listar().catch(() => []);
      this.registros.set(
        fis.filter((r) => r.activo).flatMap((r) =>
          r.registros.filter((x) => x.activo).map((x) => ({ id: x.registroPatronalId, clave: x.clave, razon: r.nombre })),
        ),
      );
    } catch (e) {
      this.avisos.error(e);
    }
  }
}

const MENSAJES: Partial<Record<string, string>> = {
  numeroEmpleado: 'Solo dígitos, máximo 8.',
  nombre: 'Escribe el nombre.',
  apellidoPaterno: 'Escribe el apellido paterno.',
  correo: 'El correo no es válido.',
  telefono: 'El teléfono no es válido.',
  fechaIngreso: 'Indica la fecha de ingreso.',
  sucursalId: 'Elige la sucursal.',
  pin: 'El PIN debe tener de 4 a 6 dígitos.',
  nss: 'El NSS son 11 números y el último debe cuadrar; revisa que esté bien escrito.',
  curp: 'La CURP son 18 caracteres.',
  rfc: 'El RFC de persona son 13 caracteres.',
};

/** NSS opcional: vacío o 11 dígitos con su dígito verificador. */
function nssValidator(c: AbstractControl): ValidationErrors | null {
  const v = String(c.value ?? '').replace(/[\s-]/g, '');
  return v === '' || nssValido(v) ? null : { nss: true };
}
