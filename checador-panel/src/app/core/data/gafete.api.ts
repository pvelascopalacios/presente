import { inject, Injectable } from '@angular/core';
import { ApiHttpService } from '../api/api-http.service';
import { ApiResponse } from '../api/api.models';

/** Gafete con QR de un empleado y la foto que lleva su credencial. */
export interface GafeteEmpleado {
  /** null: aún no tiene gafete (se crea al imprimir su credencial). */
  version: number | null;
  desde: string | null;
  /** URL temporal de la foto de la credencial; null si no tiene. */
  fotoUrl: string | null;
  /** Tiene al menos una checada con rostro de la que se puede tomar la foto. */
  puedeTomarDeChecada: boolean;
}

/** Gafetes: activarlos, imprimir credenciales y reponer un gafete perdido. */
@Injectable({ providedIn: 'root' })
export class GafeteApi {
  private readonly api = inject(ApiHttpService);

  configuracion(): Promise<{ activo: boolean }> {
    return this.api.get('/api/gafetes/configuracion');
  }

  guardar(activo: boolean): Promise<ApiResponse<{ activo: boolean }>> {
    return this.api.putRaw('/api/gafetes/configuracion', { activo });
  }

  /** PDF carta, 10 credenciales por hoja. Sin empleados: todos los activos que ves (de la sucursal, si se elige). */
  credenciales(empleadoIds: number[] | null, sucursalId: number | null): Promise<void> {
    return this.api.descargarPost('/api/gafetes/credenciales', { empleadoIds, sucursalId }, 'credenciales.pdf');
  }

  credencial(empleadoId: number): Promise<void> {
    return this.api.descargarPost(`/api/empleados/${empleadoId}/credencial`, {}, 'credencial.pdf');
  }

  estado(empleadoId: number): Promise<GafeteEmpleado> {
    return this.api.get(`/api/empleados/${empleadoId}/gafete`);
  }

  reponer(empleadoId: number): Promise<ApiResponse<GafeteEmpleado>> {
    return this.api.postRaw(`/api/empleados/${empleadoId}/gafete/reponer`);
  }

  subirFoto(empleadoId: number, foto: Blob): Promise<ApiResponse<GafeteEmpleado>> {
    const fd = new FormData();
    fd.append('foto', foto, 'foto.jpg');
    return this.api.postRaw(`/api/empleados/${empleadoId}/foto-credencial`, fd);
  }

  fotoDesdeChecada(empleadoId: number): Promise<ApiResponse<GafeteEmpleado>> {
    return this.api.postRaw(`/api/empleados/${empleadoId}/foto-credencial/desde-checada`);
  }

  quitarFoto(empleadoId: number): Promise<ApiResponse<GafeteEmpleado>> {
    return this.api.deleteRaw(`/api/empleados/${empleadoId}/foto-credencial`);
  }
}
