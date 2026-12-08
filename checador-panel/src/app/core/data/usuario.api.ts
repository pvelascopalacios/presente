import { inject, Injectable } from '@angular/core';
import { ApiHttpService } from '../api/api-http.service';
import { ApiResponse } from '../api/api.models';
import { Permiso } from '../auth/permisos';
import { ContrasenaTemporal, TitularCuenta, UsuarioPanel, UsuarioRequest } from '../models/usuario.models';

/** Administración de usuarios del panel (solo RH). */
@Injectable({ providedIn: 'root' })
export class UsuarioApi {
  private readonly api = inject(ApiHttpService);

  /** Permisos de cada plantilla, como los define el servidor. */
  plantillas(): Promise<Record<string, Permiso[]>> {
    return this.api.get('/api/usuarios/plantillas');
  }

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

  // ---- Titular de la cuenta ----

  titular(): Promise<TitularCuenta> {
    return this.api.get('/api/usuarios/titular');
  }

  transferirTitular(usuarioId: number, password: string): Promise<ApiResponse<TitularCuenta>> {
    return this.api.postRaw('/api/usuarios/titular/transferir', { usuarioId, password });
  }

  cancelarTransferencia(): Promise<ApiResponse<TitularCuenta>> {
    return this.api.postRaw('/api/usuarios/titular/cancelar');
  }

  responderTitular(acepta: boolean): Promise<ApiResponse<TitularCuenta>> {
    return this.api.postRaw(`/api/usuarios/titular/${acepta ? 'aceptar' : 'rechazar'}`);
  }
}
