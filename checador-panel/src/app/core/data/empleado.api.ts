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
  ResultadoImportacion,
  RevisionImportacion,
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

  // --- Importación masiva ---
  descargarPlantilla(): Promise<void> {
    return this.api.descargar('/api/empleados/importacion/plantilla', undefined, 'plantilla-empleados.xlsx');
  }

  /** Revisa el archivo sin guardar nada. */
  revisarImportacion(archivo: File): Promise<RevisionImportacion> {
    return this.api.post('/api/empleados/importacion/revisar', this.conArchivo(archivo));
  }

  /** Guarda las filas sin error del mismo archivo. */
  importar(archivo: File): Promise<ApiResponse<ResultadoImportacion>> {
    return this.api.postRaw('/api/empleados/importacion/importar', this.conArchivo(archivo));
  }

  private conArchivo(archivo: File): FormData {
    const fd = new FormData();
    fd.append('archivo', archivo, archivo.name);
    return fd;
  }

  // --- Turnos ---
  turnos(): Promise<Turno[]> {
    return this.api.get('/api/turnos');
  }

  historialTurnos(empleadoId: number): Promise<Asignacion[]> {
    return this.api.get(`/api/empleados/${empleadoId}/turnos`);
  }

  asignarTurno(empleadoId: number, turnoId: number, vigenteDesde: string, vigenteHasta: string | null): Promise<ApiResponse<Asignacion>> {
    return this.api.postRaw(`/api/empleados/${empleadoId}/turnos`, { turnoId, rolGrupoId: null, vigenteDesde, vigenteHasta });
  }

  /** Pasa al empleado a un grupo de un rol rotativo desde una fecha. */
  asignarRol(empleadoId: number, rolGrupoId: number, vigenteDesde: string, vigenteHasta: string | null): Promise<ApiResponse<Asignacion>> {
    return this.api.postRaw(`/api/empleados/${empleadoId}/turnos`, { turnoId: null, rolGrupoId, vigenteDesde, vigenteHasta });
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
