import { inject, Injectable } from '@angular/core';
import { ApiHttpService } from '../api/api-http.service';
import { ApiResponse } from '../api/api.models';
import { ContrasenaTemporal, UsuarioPanel, UsuarioRequest } from '../models/usuario.models';

/** Administración de usuarios del panel (solo RH). */
@Injectable({ providedIn: 'root' })
export class UsuarioApi {
  private readonly api = inject(ApiHttpService);

  listar(): Promise<UsuarioPanel[]> {
    return this.api.get('/api/usuarios');
  }

  crear(body: UsuarioRequest): Promise<ApiResponse<ContrasenaTemporal>> {
    return this.api.postRaw('/api/usuarios', body);
  }

  actualizar(id: number, body: UsuarioRequest): Promise<ApiResponse<UsuarioPanel>> {
    return this.api.putRaw(`/api/usuarios/${id}`, body);
  }

  restablecer(id: number): Promise<ApiResponse<ContrasenaTemporal>> {
    return this.api.postRaw(`/api/usuarios/${id}/restablecer`);
  }

  desbloquear(id: number): Promise<ApiResponse<UsuarioPanel>> {
    return this.api.postRaw(`/api/usuarios/${id}/desbloquear`);
  }

  estado(id: number, activo: boolean): Promise<ApiResponse<UsuarioPanel>> {
    return this.api.patchRaw(`/api/usuarios/${id}/estado`, { activo });
  }
}
