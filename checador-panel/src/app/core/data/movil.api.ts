import { inject, Injectable } from '@angular/core';
import { ApiHttpService } from '../api/api-http.service';
import { ApiResponse } from '../api/api.models';
import { CodigoMovil, Movil } from '../models/movil.models';

@Injectable({ providedIn: 'root' })
export class MovilApi {
  private readonly api = inject(ApiHttpService);

  estado(empleadoId: number): Promise<Movil> {
    return this.api.get(`/api/empleados/${empleadoId}/movil`);
  }

  permiso(empleadoId: number, permitido: boolean): Promise<ApiResponse<Movil>> {
    return this.api.putRaw(`/api/empleados/${empleadoId}/movil`, { permitido });
  }

  codigo(empleadoId: number): Promise<ApiResponse<CodigoMovil>> {
    return this.api.postRaw(`/api/empleados/${empleadoId}/movil/codigo`, {});
  }

  desvincular(empleadoId: number): Promise<ApiResponse<Movil>> {
    return this.api.postRaw(`/api/empleados/${empleadoId}/movil/desvincular`, {});
  }
}
