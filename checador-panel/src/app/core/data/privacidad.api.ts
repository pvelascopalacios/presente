import { inject, Injectable } from '@angular/core';
import { ApiHttpService } from '../api/api-http.service';
import { ApiResponse } from '../api/api.models';
import { AvisoRequest, Desacuerdo, MedioRevocacion, Privacidad, Revocacion } from '../models/privacidad.models';

@Injectable({ providedIn: 'root' })
export class PrivacidadApi {
  private readonly api = inject(ApiHttpService);

  estado(): Promise<Privacidad> {
    return this.api.get('/api/privacidad');
  }

  publicarAviso(body: AvisoRequest): Promise<ApiResponse<Privacidad>> {
    return this.api.postRaw('/api/privacidad/aviso', body);
  }

  revocaciones(empleadoId: number): Promise<Revocacion[]> {
    return this.api.get('/api/privacidad/revocaciones', { empleadoId });
  }

  revocar(body: { empleadoId: number; fechaSolicitud: string; medio: MedioRevocacion; nota: string | null }): Promise<ApiResponse<Revocacion>> {
    return this.api.postRaw('/api/privacidad/revocaciones', body);
  }

  desacuerdos(): Promise<Desacuerdo[]> {
    return this.api.get('/api/correcciones/desacuerdos');
  }

  aclarar(correccionId: number, aclaracion: string): Promise<ApiResponse<void>> {
    return this.api.postRaw(`/api/correcciones/${correccionId}/aclarar`, { aclaracion });
  }
}
