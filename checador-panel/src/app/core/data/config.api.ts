import { inject, Injectable } from '@angular/core';
import { ApiHttpService } from '../api/api-http.service';
import { ApiResponse } from '../api/api.models';
import {
  Acuerdo,
  AcuerdoRequest,
  AreaRequest,
  CodigoVinculacion,
  DiaFestivo,
  DiaFestivoRequest,
  DispositivoRequest,
  Empresa,
  EmpresaRequest,
  SucursalRequest,
  TipoIncidenciaRequest,
  TurnoRequest,
} from '../models/config.models';
import { Area, Puesto, Turno } from '../models/empleado.models';
import { TipoIncidencia } from '../models/jornada.models';
import { Dispositivo, FirmaEstado, Sucursal, UltimaUbicacion } from '../models/panel.models';

/** Turnos, festivos, tablets y catálogos de la empresa (pantallas solo de RH). */
@Injectable({ providedIn: 'root' })
export class ConfigApi {
  private readonly api = inject(ApiHttpService);

  // --- Turnos ---
  turnos(): Promise<Turno[]> {
    return this.api.get('/api/turnos');
  }

  /** El backend manda en `messages` el aviso si el turno quedará fuera de ley con el siguiente cambio de la LFT. */
  crearTurno(body: TurnoRequest): Promise<ApiResponse<Turno>> {
    return this.api.postRaw('/api/turnos', body);
  }

  actualizarTurno(id: number, body: TurnoRequest): Promise<ApiResponse<Turno>> {
    return this.api.putRaw(`/api/turnos/${id}`, body);
  }

  estadoTurno(id: number, activo: boolean): Promise<ApiResponse<Turno>> {
    return this.api.patchRaw(`/api/turnos/${id}/estado`, { activo });
  }

  // --- Días festivos ---
  festivos(anio: number): Promise<DiaFestivo[]> {
    return this.api.get('/api/dias-festivos', { anio });
  }

  crearFestivo(body: DiaFestivoRequest): Promise<ApiResponse<DiaFestivo>> {
    return this.api.postRaw('/api/dias-festivos', body);
  }

  cargarOficiales(anio: number): Promise<ApiResponse<DiaFestivo[]>> {
    return this.api.postRaw('/api/dias-festivos/oficiales', {}, { anio });
  }

  eliminarFestivo(id: number): Promise<ApiResponse<void>> {
    return this.api.deleteRaw(`/api/dias-festivos/${id}`);
  }

  // --- Tablets ---
  dispositivos(): Promise<Dispositivo[]> {
    return this.api.get('/api/dispositivos');
  }

  crearDispositivo(body: DispositivoRequest): Promise<ApiResponse<CodigoVinculacion>> {
    return this.api.postRaw('/api/dispositivos', body);
  }

  /** Código nuevo de vinculación (30 min, un solo uso). Desvincula la tablet que tenga ese registro. */
  nuevoCodigo(id: number): Promise<ApiResponse<CodigoVinculacion>> {
    return this.api.postRaw(`/api/dispositivos/${id}/codigo`);
  }

  estadoDispositivo(id: number, activo: boolean): Promise<ApiResponse<Dispositivo>> {
    return this.api.patchRaw(`/api/dispositivos/${id}/estado`, { activo });
  }

  // --- Empresa ---
  empresa(): Promise<Empresa> {
    return this.api.get('/api/empresa');
  }

  guardarEmpresa(body: EmpresaRequest): Promise<ApiResponse<Empresa>> {
    return this.api.putRaw('/api/empresa', body);
  }

  // --- Sucursales, áreas y puestos ---
  sucursales(): Promise<Sucursal[]> {
    return this.api.get('/api/sucursales');
  }

  guardarSucursal(id: number | null, body: SucursalRequest): Promise<ApiResponse<Sucursal>> {
    return id ? this.api.putRaw(`/api/sucursales/${id}`, body) : this.api.postRaw('/api/sucursales', body);
  }

  /** Última checada desde celular en la sucursal (null si no hay), para tomar de ahí el punto de la zona. */
  ultimaUbicacion(id: number): Promise<UltimaUbicacion | null> {
    return this.api.get(`/api/sucursales/${id}/ultima-ubicacion`);
  }

  estadoSucursal(id: number, activo: boolean): Promise<ApiResponse<Sucursal>> {
    return this.api.patchRaw(`/api/sucursales/${id}/estado`, { activo });
  }

  areas(): Promise<Area[]> {
    return this.api.get('/api/areas');
  }

  guardarArea(id: number | null, body: AreaRequest): Promise<ApiResponse<Area>> {
    return id ? this.api.putRaw(`/api/areas/${id}`, body) : this.api.postRaw('/api/areas', body);
  }

  estadoArea(id: number, activo: boolean): Promise<ApiResponse<Area>> {
    return this.api.patchRaw(`/api/areas/${id}/estado`, { activo });
  }

  puestos(): Promise<Puesto[]> {
    return this.api.get('/api/puestos');
  }

  guardarPuesto(id: number | null, nombre: string): Promise<ApiResponse<Puesto>> {
    return id ? this.api.putRaw(`/api/puestos/${id}`, { nombre }) : this.api.postRaw('/api/puestos', { nombre });
  }

  estadoPuesto(id: number, activo: boolean): Promise<ApiResponse<Puesto>> {
    return this.api.patchRaw(`/api/puestos/${id}/estado`, { activo });
  }

  // --- Tipos de incidencia ---
  tiposIncidencia(): Promise<TipoIncidencia[]> {
    return this.api.get('/api/tipos-incidencia');
  }

  guardarTipo(id: number | null, body: TipoIncidenciaRequest): Promise<ApiResponse<TipoIncidencia>> {
    return id ? this.api.putRaw(`/api/tipos-incidencia/${id}`, body) : this.api.postRaw('/api/tipos-incidencia', body);
  }

  // --- Acuerdo de registro ---
  acuerdos(): Promise<Acuerdo[]> {
    return this.api.get('/api/acuerdos');
  }

  publicarAcuerdo(body: AcuerdoRequest): Promise<ApiResponse<Acuerdo>> {
    return this.api.postRaw('/api/acuerdos', body);
  }

  firmas(versionId?: number | null): Promise<FirmaEstado[]> {
    return this.api.get('/api/acuerdos/firmas', { versionId });
  }

  // --- Mantenimiento ---
  /** Vuelve a calcular las jornadas de un rango (después de cambiar turnos o festivos). */
  recalcularJornadas(desde: string, hasta: string): Promise<ApiResponse<number>> {
    return this.api.postRaw('/api/jornadas/recalcular', {}, { desde, hasta });
  }
}
