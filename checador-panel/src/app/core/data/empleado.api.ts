import { inject, Injectable } from '@angular/core';
import { ApiHttpService } from '../api/api-http.service';
import { ApiResponse } from '../api/api.models';
import {
  Area,
  Asignacion,
  CodigoEnrolamiento,
  Empleado,
  EmpleadoRequest,
  Firma,
  Puesto,
  RostroEstado,
  Turno,
} from '../models/empleado.models';

/** Empleados, sus turnos, su rostro y los catálogos que usa el formulario. */
@Injectable({ providedIn: 'root' })
export class EmpleadoApi {
  private readonly api = inject(ApiHttpService);

  buscar(q?: string, activo?: boolean | null): Promise<Empleado[]> {
    return this.api.get('/api/empleados', { q, activo });
  }

  obtener(id: number): Promise<Empleado> {
    return this.api.get(`/api/empleados/${id}`);
  }

  crear(empleado: EmpleadoRequest, pin: string): Promise<ApiResponse<Empleado>> {
    return this.api.postRaw('/api/empleados', { empleado, pin });
  }

  actualizar(id: number, empleado: EmpleadoRequest): Promise<ApiResponse<Empleado>> {
    return this.api.putRaw(`/api/empleados/${id}`, empleado);
  }

  baja(id: number, fechaBaja: string, motivo: string | null): Promise<ApiResponse<Empleado>> {
    return this.api.postRaw(`/api/empleados/${id}/baja`, { fechaBaja, motivo });
  }

  /** Un año después de la baja (art. 804 LFT): borra las fotos; las checadas se conservan. */
  depurarFotos(id: number): Promise<ApiResponse<Empleado>> {
    return this.api.postRaw(`/api/empleados/${id}/depurar-fotos`);
  }

  reactivar(id: number): Promise<ApiResponse<Empleado>> {
    return this.api.postRaw(`/api/empleados/${id}/reactivar`);
  }

  cambiarPin(id: number, pin: string): Promise<ApiResponse<void>> {
    return this.api.putRaw(`/api/empleados/${id}/pin`, { pin });
  }

  // --- Turnos ---
  turnos(): Promise<Turno[]> {
    return this.api.get('/api/turnos');
  }

  historialTurnos(empleadoId: number): Promise<Asignacion[]> {
    return this.api.get(`/api/empleados/${empleadoId}/turnos`);
  }

  asignarTurno(empleadoId: number, turnoId: number, vigenteDesde: string, vigenteHasta: string | null): Promise<ApiResponse<Asignacion>> {
    return this.api.postRaw(`/api/empleados/${empleadoId}/turnos`, { turnoId, vigenteDesde, vigenteHasta });
  }

  // --- Rostro ---
  rostro(empleadoId: number): Promise<RostroEstado> {
    return this.api.get(`/api/empleados/${empleadoId}/rostro`);
  }

  codigoRostro(empleadoId: number): Promise<ApiResponse<CodigoEnrolamiento>> {
    return this.api.postRaw(`/api/empleados/${empleadoId}/rostro/codigo`);
  }

  borrarRostro(empleadoId: number, motivo: string): Promise<ApiResponse<RostroEstado>> {
    return this.api.postRaw(`/api/empleados/${empleadoId}/rostro/borrar`, { motivo });
  }

  // --- Catálogos y acuerdo ---
  areas(): Promise<Area[]> {
    return this.api.get('/api/areas');
  }

  puestos(): Promise<Puesto[]> {
    return this.api.get('/api/puestos');
  }

  firmas(): Promise<Firma[]> {
    return this.api.get('/api/acuerdos/firmas');
  }
}
