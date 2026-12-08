import { inject, Injectable } from '@angular/core';
import { ApiHttpService } from '../api/api-http.service';
import { ApiResponse } from '../api/api.models';
import { RazonSocial, RegistroPatronal } from '../models/fiscal.models';

@Injectable({ providedIn: 'root' })
export class FiscalApi {
  private readonly api = inject(ApiHttpService);

  listar(): Promise<RazonSocial[]> {
    return this.api.get('/api/razones-sociales');
  }

  guardarRazonSocial(id: number | null, body: { nombre: string; rfc: string | null }): Promise<ApiResponse<RazonSocial>> {
    return id ? this.api.putRaw(`/api/razones-sociales/${id}`, body) : this.api.postRaw('/api/razones-sociales', body);
  }

  estadoRazonSocial(id: number, activo: boolean): Promise<ApiResponse<RazonSocial>> {
    return this.api.patchRaw(`/api/razones-sociales/${id}/estado`, { activo });
  }

  guardarRegistro(
    id: number | null,
    body: { razonSocialId: number; clave: string; descripcion: string | null },
  ): Promise<ApiResponse<RegistroPatronal>> {
    return id ? this.api.putRaw(`/api/registros-patronales/${id}`, body) : this.api.postRaw('/api/registros-patronales', body);
  }

  estadoRegistro(id: number, activo: boolean): Promise<ApiResponse<RegistroPatronal>> {
    return this.api.patchRaw(`/api/registros-patronales/${id}/estado`, { activo });
  }
}
