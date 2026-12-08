import { Component, inject, OnInit, signal } from '@angular/core';
import { ApiHttpService, mensajeDe } from '../../../core/api/api-http.service';
import { AvisoService } from '../../../core/ui/aviso.service';

type Modo = 'APAGADA' | 'SOSPECHA' | 'SIEMPRE';

interface PruebaVidaConfig {
  modo: Modo;
  /** modo null = la sucursal usa lo de la empresa. */
  sucursales: { sucursalId: number; nombre: string; modo: Modo | null }[];
}

/** Configuración → Prueba de vida: cuándo pide la tablet un gesto al checar con rostro. */
@Component({
  selector: 'app-prueba-vida',
  templateUrl: './prueba-vida.html',
  styleUrl: './prueba-vida.scss',
})
export class PruebaVida implements OnInit {
  private readonly api = inject(ApiHttpService);
  private readonly avisos = inject(AvisoService);

  protected readonly opciones: { id: Modo; titulo: string; texto: string }[] = [
    { id: 'APAGADA', titulo: 'Apagada', texto: 'Checan solo con el rostro, como hasta ahora.' },
    {
      id: 'SOSPECHA',
      titulo: 'Solo si algo se ve raro',
      texto: 'Pide el gesto si la cara parece foto o pantalla, si el parecido es bajo y, de vez en cuando, al azar. Necesita el modelo anti-foto en el equipo; sin él, el gesto se pide siempre.',
    },
    { id: 'SIEMPRE', titulo: 'Siempre', texto: 'Recomendado. Un gesto en cada checada con rostro: una foto nunca pasa. Agrega unos 2 segundos.' },
  ];

  protected readonly datos = signal<PruebaVidaConfig | null>(null);
  protected readonly guardando = signal(false);

  async ngOnInit(): Promise<void> {
    try {
      this.datos.set(await this.api.get<PruebaVidaConfig>('/api/prueba-vida'));
    } catch (e) {
      this.avisos.error(e);
    }
  }

  protected async elegir(modo: Modo): Promise<void> {
    if (this.datos()?.modo === modo || this.guardando()) {
      return;
    }
    this.guardando.set(true);
    try {
      const r = await this.api.putRaw<PruebaVidaConfig>('/api/prueba-vida', { modo });
      this.datos.set(r.data!);
      this.avisos.ok(mensajeDe(r, 'Guardado.'));
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.guardando.set(false);
    }
  }

  protected async elegirSucursal(sucursalId: number, ev: Event): Promise<void> {
    const v = (ev.target as HTMLSelectElement).value;
    const modo = v === 'EMPRESA' ? null : (v as Modo);
    this.guardando.set(true);
    try {
      const r = await this.api.putRaw<PruebaVidaConfig>(`/api/prueba-vida/sucursales/${sucursalId}`, { modo });
      this.datos.set(r.data!);
      this.avisos.ok(mensajeDe(r, 'Guardado.'));
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.guardando.set(false);
    }
  }

  protected titulo(m: Modo): string {
    return this.opciones.find((o) => o.id === m)?.titulo ?? m;
  }
}
