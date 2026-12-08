import { inject, Injectable } from '@angular/core';
import { ApiHttpService } from '../api/api-http.service';
import { ApiResponse } from '../api/api.models';
import { RolRotativo, RolRotativoRequest } from '../models/rol-rotativo.models';

@Injectable({ providedIn: 'root' })
export class RolRotativoApi {
  private readonly api = inject(ApiHttpService);

  listar(): Promise<RolRotativo[]> {
    return this.api.get('/api/roles-rotativos');
  }

  crear(body: RolRotativoRequest): Promise<ApiResponse<RolRotativo>> {
    return this.api.postRaw('/api/roles-rotativos', body);
  }

  actualizar(id: number, body: RolRotativoRequest): Promise<ApiResponse<RolRotativo>> {
    return this.api.putRaw(`/api/roles-rotativos/${id}`, body);
  }

  estado(id: number, activo: boolean): Promise<ApiResponse<RolRotativo>> {
    return this.api.patchRaw(`/api/roles-rotativos/${id}/estado`, { activo });
  }
}
