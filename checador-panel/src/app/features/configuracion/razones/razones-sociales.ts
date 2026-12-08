import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { mensajeDe } from '../../../core/api/api-http.service';
import { UiApiError } from '../../../core/api/api.models';
import { FiscalApi } from '../../../core/data/fiscal.api';
import { RazonSocial, REGISTRO_RE, RegistroPatronal, RFC_PATRON_RE } from '../../../core/models/fiscal.models';
import { AvisoService } from '../../../core/ui/aviso.service';
import { PanelLateral } from '../../../shared/panel-lateral/panel-lateral';

type Edicion =
  | { tipo: 'RS'; id: number | null }
  | { tipo: 'RP'; id: number | null; razonSocialId: number };

/** Configuración → Razones sociales e IMSS: quién paga (con su RFC) y sus registros patronales. */
@Component({
  selector: 'app-razones-sociales',
  imports: [PanelLateral],
  templateUrl: './razones-sociales.html',
  styleUrl: './razones-sociales.scss',
})
export class RazonesSociales implements OnInit {
  private readonly api = inject(FiscalApi);
  private readonly avisos = inject(AvisoService);

  protected readonly lista = signal<RazonSocial[]>([]);
  protected readonly cargando = signal(true);
  protected readonly verInactivas = signal(false);
  protected readonly visibles = computed(() => this.lista().filter((r) => r.activo || this.verInactivas()));
  protected readonly inactivas = computed(() => this.lista().filter((r) => !r.activo).length);
  protected readonly sinRegistros = computed(() => this.lista().every((r) => r.registros.length === 0));

  // Panel de edición
  protected readonly edicion = signal<Edicion | null>(null);
  protected readonly nombre = signal('');
  protected readonly rfc = signal('');
  protected readonly clave = signal('');
  protected readonly descripcion = signal('');
  protected readonly razonDelRegistro = signal(0);
  protected readonly guardando = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly rfcOk = computed(() => !this.rfc().trim() || RFC_PATRON_RE.test(this.rfc().trim().toUpperCase()));
  protected readonly claveOk = computed(() => REGISTRO_RE.test(this.clave().trim().toUpperCase()));
  protected readonly titulo = computed(() => {
    const e = this.edicion();
    if (!e) {
      return '';
    }
    if (e.tipo === 'RS') {
      return e.id ? 'Editar razón social' : 'Nueva razón social';
    }
    return e.id ? 'Editar registro patronal' : 'Nuevo registro patronal';
  });
  protected readonly actual = computed(() => {
    const e = this.edicion();
    if (!e || !e.id) {
      return null;
    }
    if (e.tipo === 'RS') {
      return { activo: this.lista().find((r) => r.razonSocialId === e.id)?.activo ?? true, principal: this.esPrincipal(e.id) };
    }
    return { activo: this.registro(e.id)?.activo ?? true, principal: false };
  });

  ngOnInit(): void {
    void this.cargar();
  }

  private async cargar(): Promise<void> {
    this.cargando.set(true);
    try {
      this.lista.set(await this.api.listar());
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.cargando.set(false);
    }
  }

  protected nuevaRazon(): void {
    this.nombre.set('');
    this.rfc.set('');
    this.error.set(null);
    this.edicion.set({ tipo: 'RS', id: null });
  }

  protected editarRazon(r: RazonSocial): void {
    this.nombre.set(r.nombre);
    this.rfc.set(r.rfc ?? '');
    this.error.set(null);
    this.edicion.set({ tipo: 'RS', id: r.razonSocialId });
  }

  protected nuevoRegistro(r: RazonSocial): void {
    this.clave.set('');
    this.descripcion.set('');
    this.razonDelRegistro.set(r.razonSocialId);
    this.error.set(null);
    this.edicion.set({ tipo: 'RP', id: null, razonSocialId: r.razonSocialId });
  }

  protected editarRegistro(x: RegistroPatronal): void {
    this.clave.set(x.clave);
    this.descripcion.set(x.descripcion ?? '');
    this.razonDelRegistro.set(x.razonSocialId);
    this.error.set(null);
    this.edicion.set({ tipo: 'RP', id: x.registroPatronalId, razonSocialId: x.razonSocialId });
  }

  protected cerrar(): void {
    this.edicion.set(null);
  }

  protected async guardar(): Promise<void> {
    const e = this.edicion();
    if (!e) {
      return;
    }
    this.error.set(null);
    if (e.tipo === 'RS') {
      if (this.nombre().trim().length < 2) {
        this.error.set('Escribe la razón social.');
        return;
      }
      if (!this.rfcOk()) {
        this.error.set('El RFC no es válido (12 caracteres para empresa, 13 para persona física).');
        return;
      }
    } else if (!this.claveOk()) {
      this.error.set('El registro patronal es una letra y 10 números, por ejemplo Y5412345105.');
      return;
    }
    this.guardando.set(true);
    try {
      const r =
        e.tipo === 'RS'
          ? await this.api.guardarRazonSocial(e.id, { nombre: this.nombre().trim(), rfc: this.rfc().trim().toUpperCase() || null })
          : await this.api.guardarRegistro(e.id, {
              razonSocialId: Number(this.razonDelRegistro()),
              clave: this.clave().trim().toUpperCase(),
              descripcion: this.descripcion().trim() || null,
            });
      this.avisos.ok(mensajeDe(r, 'Guardado.'));
      this.edicion.set(null);
      await this.cargar();
    } catch (err) {
      this.error.set(err instanceof UiApiError ? err.message : 'No se pudo guardar.');
    } finally {
      this.guardando.set(false);
    }
  }

  protected async cambiarEstado(): Promise<void> {
    const e = this.edicion();
    const a = this.actual();
    if (!e || !e.id || !a) {
      return;
    }
    try {
      const r = e.tipo === 'RS' ? await this.api.estadoRazonSocial(e.id, !a.activo) : await this.api.estadoRegistro(e.id, !a.activo);
      this.avisos.ok(mensajeDe(r, 'Listo.'));
      this.edicion.set(null);
      await this.cargar();
    } catch (err) {
      this.error.set(err instanceof UiApiError ? err.message : 'No se pudo cambiar.');
    }
  }

  protected elegirRazon(e: Event): void {
    this.razonDelRegistro.set(Number((e.target as HTMLSelectElement).value));
  }

  protected valor(e: Event): string {
    return (e.target as HTMLInputElement).value;
  }

  protected plural(n: number, uno: string, varios: string): string {
    return `${n} ${n === 1 ? uno : varios}`;
  }

  private esPrincipal(id: number): boolean {
    return this.lista().find((r) => r.razonSocialId === id)?.principal ?? false;
  }

  private registro(id: number): RegistroPatronal | undefined {
    return this.lista().flatMap((r) => r.registros).find((x) => x.registroPatronalId === id);
  }
}
