import { inject, Injectable } from '@angular/core';
import { ApiHttpService } from '../../../core/api/api-http.service';
import { EmpresaCliente, TipoDescarga } from './contador.models';

@Injectable({ providedIn: 'root' })
export class ContadorApi {
  private readonly api = inject(ApiHttpService);

  empresas(): Promise<EmpresaCliente[]> {
    return this.api.get('/api/contador/empresas');
  }

  /** Un .zip con una carpeta por empresa. */
  descargar(desde: string, hasta: string, tipos: TipoDescarga[], empresas: number[]): Promise<void> {
    return this.api.descargar('/api/contador/exportar',
      { desde, hasta, tipos: tipos.join(','), empresas: empresas.join(',') }, `checadas_${desde}_${hasta}.zip`);
  }
}
