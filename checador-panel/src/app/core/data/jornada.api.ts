import { inject, Injectable } from '@angular/core';
import { ApiHttpService } from '../api/api-http.service';
import { ApiResponse } from '../api/api.models';
import { EstadoIncidencia, Incidencia, Semana, TipoIncidencia, Vacaciones } from '../models/jornada.models';

/** Jornadas, incidencias y vacaciones. */
@Injectable({ providedIn: 'root' })
export class JornadaApi {
  private readonly api = inject(ApiHttpService);

  // --- Jornadas ---
  semana(fecha: string, empleadoId?: number | null): Promise<Semana[]> {
    return this.api.get('/api/jornadas/semana', { fecha, empleadoId });
  }

  recalcular(desde: string, hasta: string, empleadoId?: number | null): Promise<ApiResponse<number>> {
    return this.api.postRaw('/api/jornadas/recalcular', {}, { desde, hasta, empleadoId });
  }

  // --- Incidencias ---
  incidencias(estado?: EstadoIncidencia | null, desde?: string, hasta?: string): Promise<Incidencia[]> {
    return this.api.get('/api/incidencias', { estado, desde, hasta });
  }

  crearIncidencia(body: {
    empleadoId: number;
    tipoIncidenciaId: number;
    fechaInicio: string;
    fechaFin: string;
    folio: string | null;
    motivo: string;
  }): Promise<ApiResponse<Incidencia>> {
    return this.api.postRaw('/api/incidencias', body);
  }

  resolverIncidencia(id: number, aprobar: boolean, comentario: string | null): Promise<ApiResponse<Incidencia>> {
    return this.api.putRaw(`/api/incidencias/${id}/resolver`, { aprobar, comentario });
  }

  cancelarIncidencia(id: number, motivo: string): Promise<ApiResponse<Incidencia>> {
    return this.api.postRaw(`/api/incidencias/${id}/cancelar`, { motivo });
  }

  diasLaborables(empleadoId: number, desde: string, hasta: string): Promise<number> {
    return this.api.get('/api/incidencias/dias-laborables', { empleadoId, desde, hasta });
  }

  tiposIncidencia(): Promise<TipoIncidencia[]> {
    return this.api.get('/api/tipos-incidencia');
  }

  // --- Vacaciones ---
  vacaciones(empleadoId: number): Promise<Vacaciones> {
    return this.api.get(`/api/empleados/${empleadoId}/vacaciones`);
  }

  ajustarVacaciones(empleadoId: number, dias: number, motivo: string): Promise<ApiResponse<Vacaciones>> {
    return this.api.postRaw(`/api/empleados/${empleadoId}/vacaciones/ajustes`, { dias, motivo });
  }
}
