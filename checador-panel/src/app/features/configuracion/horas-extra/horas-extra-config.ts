import { Component, inject, OnInit, signal } from '@angular/core';
import { ApiHttpService, mensajeDe } from '../../../core/api/api-http.service';
import { AvisoService } from '../../../core/ui/aviso.service';

interface ConfiguracionExtra {
  requiereAprobacion: boolean;
}

/** Configuración → Horas extra: si la extra pasa sola a nómina o espera la aprobación del jefe. */
@Component({
  selector: 'app-horas-extra-config',
  templateUrl: './horas-extra-config.html',
  styleUrl: '../prueba-vida/prueba-vida.scss',
})
export class HorasExtraConfig implements OnInit {
  private readonly api = inject(ApiHttpService);
  private readonly avisos = inject(AvisoService);

  protected readonly opciones: { id: boolean; titulo: string; texto: string }[] = [
    { id: false, titulo: 'Pasan solas a nómina', texto: 'Todo el tiempo extra calculado va al concentrado de nómina, como hasta ahora.' },
    {
      id: true,
      titulo: 'Requieren aprobación del jefe',
      texto: 'La extra queda por aprobar. El jefe la aprueba completa, en parte o no la autoriza, y a nómina solo pasa lo aprobado.',
    },
  ];

  protected readonly datos = signal<ConfiguracionExtra | null>(null);
  protected readonly guardando = signal(false);

  async ngOnInit(): Promise<void> {
    try {
      this.datos.set(await this.api.get<ConfiguracionExtra>('/api/horas-extra/configuracion'));
    } catch (e) {
      this.avisos.error(e);
    }
  }

  protected async elegir(requiere: boolean): Promise<void> {
    if (this.datos()?.requiereAprobacion === requiere || this.guardando()) {
      return;
    }
    this.guardando.set(true);
    try {
      const r = await this.api.putRaw<ConfiguracionExtra>('/api/horas-extra/configuracion', { requiereAprobacion: requiere });
      this.datos.set(r.data!);
      this.avisos.ok(mensajeDe(r, 'Guardado.'));
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.guardando.set(false);
    }
  }
}
