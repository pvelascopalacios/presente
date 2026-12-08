import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../core/auth/auth.service';
import { AvisosApi } from '../../core/data/avisos.api';
import { CorreoEmpresa, DiasResumen, MisAvisos, MisAvisosRequest } from '../../core/models/avisos.models';
import { AvisoService } from '../../core/ui/aviso.service';
import { ConsolaIcono } from '../consola/nucleo/consola-icono';

type Interruptor = 'resumenDia' | 'extra' | 'solicitudes' | 'semanal' | 'equipos';

@Component({
  selector: 'app-mis-avisos',
  imports: [FormsModule, ConsolaIcono],
  templateUrl: './mis-avisos.html',
  styleUrl: './mis-avisos.scss',
})
export class MisAvisosPagina implements OnInit {
  private readonly api = inject(AvisosApi);
  private readonly avisos = inject(AvisoService);
  private readonly auth = inject(AuthService);

  protected readonly horas = [5, 6, 7, 8, 9, 10, 11, 12, 13, 14];
  protected readonly dias: { id: DiasResumen; texto: string }[] = [
    { id: 'LUN_VIE', texto: 'Lunes a viernes' },
    { id: 'LUN_SAB', texto: 'Lunes a sábado' },
    { id: 'TODOS', texto: 'Todos los días' },
  ];

  protected readonly datos = signal<MisAvisos | null>(null);
  protected readonly guardando = signal(false);
  protected readonly probando = signal(false);
  protected readonly esAdmin = computed(() => this.auth.usuario()?.rol === 'ADMIN_RH');

  protected readonly empresa = signal<CorreoEmpresa | null>(null);
  protected remitenteNombre = '';
  protected responderA = '';
  protected readonly guardandoEmpresa = signal(false);

  protected readonly ninguno = computed(() => {
    const d = this.datos();
    return !!d && !d.resumenDia.disponible && !d.extra.disponible && !d.solicitudes.disponible && !d.semanal.disponible
      && !d.equipos?.disponible;
  });

  protected readonly activos = computed(() => {
    const d = this.datos();
    return d ? [d.resumenDia, d.extra, d.solicitudes, d.semanal, d.equipos].filter((o) => o?.activo).length : 0;
  });

  async ngOnInit(): Promise<void> {
    try {
      this.datos.set(await this.api.mios());
    } catch (e) {
      this.avisos.error(e);
    }
    if (this.esAdmin()) {
      try {
        const emp = await this.api.empresa();
        this.empresa.set(emp);
        this.remitenteNombre = emp.remitenteNombre ?? '';
        this.responderA = emp.responderA ?? '';
      } catch (e) {
        this.avisos.error(e);
      }
    }
  }

  protected cambiar(campo: Interruptor, e: Event): void {
    const el = e.target as HTMLInputElement;
    void this.guardar({ [campo]: el.checked }).then((ok) => {
      if (!ok) {
        el.checked = !el.checked;
      }
    });
  }

  protected cambiarHora(e: Event): void {
    void this.guardar({ resumenHora: Number((e.target as HTMLSelectElement).value) });
  }

  protected readonly minutosEquipos = [
    { min: 15, texto: '15 min' },
    { min: 30, texto: '30 min' },
    { min: 60, texto: '1 hora' },
    { min: 120, texto: '2 horas' },
  ];

  protected cambiarMinutosEquipos(min: number): void {
    if (this.datos()?.equiposMinutos !== min) {
      void this.guardar({ equiposMinutos: min });
    }
  }

  protected cambiarDias(e: Event): void {
    void this.guardar({ resumenDias: (e.target as HTMLSelectElement).value as DiasResumen });
  }

  private async guardar(cambio: Partial<MisAvisosRequest>): Promise<boolean> {
    const d = this.datos();
    if (!d) {
      return false;
    }
    const r: MisAvisosRequest = {
      resumenDia: d.resumenDia.activo,
      resumenHora: d.resumenHora,
      resumenDias: d.resumenDias,
      extra: d.extra.activo,
      solicitudes: d.solicitudes.activo,
      semanal: d.semanal.activo,
      ...(d.equipos ? { equipos: d.equipos.activo, equiposMinutos: d.equiposMinutos ?? 30 } : {}),
      ...cambio,
    };
    this.guardando.set(true);
    try {
      this.datos.set(await this.api.guardar(r));
      this.avisos.ok('Tus avisos quedaron guardados.');
      return true;
    } catch (e) {
      this.avisos.error(e);
      return false;
    } finally {
      this.guardando.set(false);
    }
  }

  protected async prueba(): Promise<void> {
    this.probando.set(true);
    try {
      this.avisos.ok(await this.api.prueba());
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.probando.set(false);
    }
  }

  protected async guardarEmpresa(): Promise<void> {
    this.guardandoEmpresa.set(true);
    try {
      const emp = await this.api.guardarEmpresa(this.remitenteNombre.trim() || null, this.responderA.trim() || null);
      this.empresa.set(emp);
      this.remitenteNombre = emp.remitenteNombre ?? '';
      this.responderA = emp.responderA ?? '';
      this.datos.set(await this.api.mios());
      this.avisos.ok('El remitente quedó guardado.');
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.guardandoEmpresa.set(false);
    }
  }

  protected textoHora(h: number): string {
    return `${h}:00`;
  }
}
