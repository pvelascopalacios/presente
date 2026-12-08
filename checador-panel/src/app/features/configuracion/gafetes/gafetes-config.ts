import { Component, inject, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { mensajeDe } from '../../../core/api/api-http.service';
import { GafeteApi } from '../../../core/data/gafete.api';
import { AvisoService } from '../../../core/ui/aviso.service';

/** Configuración → Gafete con QR: permitir checar mostrando la credencial a la cámara. */
@Component({
  selector: 'app-gafetes-config',
  imports: [RouterLink],
  templateUrl: './gafetes-config.html',
  styleUrl: '../prueba-vida/prueba-vida.scss',
})
export class GafetesConfig implements OnInit {
  private readonly api = inject(GafeteApi);
  private readonly avisos = inject(AvisoService);

  protected readonly opciones: { id: boolean; titulo: string; texto: string }[] = [
    { id: false, titulo: 'Solo rostro y PIN', texto: 'Como hasta ahora. Las credenciales se pueden imprimir igual, solo como identificación.' },
    {
      id: true,
      titulo: 'También con gafete',
      texto: 'Quien muestre su credencial a la cámara de la tablet o del celular de cuadrilla checa al instante, con foto del momento.',
    },
  ];

  protected readonly activo = signal<boolean | null>(null);
  protected readonly guardando = signal(false);

  async ngOnInit(): Promise<void> {
    try {
      this.activo.set((await this.api.configuracion()).activo);
    } catch (e) {
      this.avisos.error(e);
    }
  }

  protected async elegir(activo: boolean): Promise<void> {
    if (this.activo() === activo || this.guardando()) {
      return;
    }
    this.guardando.set(true);
    try {
      const r = await this.api.guardar(activo);
      this.activo.set(r.data!.activo);
      this.avisos.ok(mensajeDe(r, 'Guardado.'));
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.guardando.set(false);
    }
  }
}
