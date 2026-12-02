import { inject, Injectable } from '@angular/core';
import { ApiHttpService } from '../api/api-http.service';
import { ApiResponse } from '../api/api.models';
import {
  Alerta,
  Checada,
  ChecadaRechazada,
  Correccion,
  Dispositivo,
  EmpleadoResumen,
  EnVivo,
  FirmaEstado,
  Sucursal,
  UmbralesRostro,
  Verificacion,
} from '../models/panel.models';

/** Llamadas del panel agrupadas por tema (una sola clase para no dispersar URLs). */
@Injectable({ providedIn: 'root' })
export class PanelApi {
  private readonly api = inject(ApiHttpService);

  // --- Tablero ---
  enVivo(sucursalId?: number | null): Promise<EnVivo> {
    return this.api.get('/api/panel/en-vivo', { sucursalId });
  }

  alertas(estado?: 'ABIERTA' | 'ATENDIDA' | 'SIN_EFECTO'): Promise<Alerta[]> {
    return this.api.get('/api/alertas', { estado });
  }

  atenderAlerta(id: number, nota: string): Promise<ApiResponse<Alerta>> {
    return this.api.putRaw(`/api/alertas/${id}/atender`, { nota });
  }

  // --- Checadas ---
  checadasDelDia(fecha: string, empleadoId?: number | null): Promise<Checada[]> {
    return this.api.get('/api/checadas', { fecha, empleadoId });
  }

  checadasPorRevisar(): Promise<Checada[]> {
    return this.api.get('/api/checadas/por-revisar');
  }

  revisar(checadaId: number, estado: 'CONFIRMADA' | 'RECHAZADA', comentario: string | null): Promise<ApiResponse<Checada>> {
    return this.api.putRaw(`/api/checadas/${checadaId}/revision`, { estado, comentario });
  }

  /** Recalcula toda la cadena de huellas en la base; el mensaje dice si está íntegra. */
  umbralesRostro(): Promise<UmbralesRostro> {
    return this.api.get('/api/checadas/umbrales-rostro');
  }

  verificarCadena(): Promise<ApiResponse<Verificacion>> {
    return this.api.getRaw('/api/checadas/verificar-cadena');
  }

  // --- Correcciones ---
  checadasRechazadas(estado: 'PENDIENTE' | 'CORREGIDA' | 'DESCARTADA' | 'TODAS' = 'PENDIENTE'): Promise<ChecadaRechazada[]> {
    return this.api.get('/api/checadas/rechazadas', { estado });
  }

  atenderRechazada(id: number, estado: 'CORREGIDA' | 'DESCARTADA', nota: string | null): Promise<ApiResponse<void>> {
    return this.api.putRaw(`/api/checadas/rechazadas/${id}`, { estado, nota });
  }

  correcciones(estado?: 'SOLICITADA' | 'APROBADA' | 'RECHAZADA'): Promise<Correccion[]> {
    return this.api.get('/api/correcciones', { estado });
  }

  solicitarCorreccion(body: {
    empleadoId: number;
    tipo: 'ALTA' | 'ANULACION';
    checadaId?: number | null;
    tipoChecada?: 'ENTRADA' | 'SALIDA' | null;
    fechaHora?: string | null;
    /** Cambio de hora: la checada que se reemplaza (al aprobarse se anula). */
    reemplazaChecadaId?: number | null;
    motivo: string;
  }): Promise<ApiResponse<Correccion>> {
    return this.api.postRaw('/api/correcciones', body);
  }

  /** Corrección de hora directa (RH o contador): queda aplicada al momento, con rastro. */
  corregirDirecto(body: {
    empleadoId: number;
    checadaId?: number | null;
    tipoChecada?: 'ENTRADA' | 'SALIDA' | null;
    fechaHora: string;
    motivo: string;
  }): Promise<ApiResponse<Correccion>> {
    return this.api.postRaw('/api/correcciones/directa', body);
  }

  /** Revierte una checada que salió de una corrección (solo RH). */
  revertirCorreccion(checadaId: number, motivo: string): Promise<ApiResponse<Correccion>> {
    return this.api.postRaw(`/api/checadas/${checadaId}/revertir`, { motivo });
  }

  resolverCorreccion(id: number, aprobar: boolean, comentario: string | null): Promise<ApiResponse<Correccion>> {
    return this.api.putRaw(`/api/correcciones/${id}/resolver`, { aprobar, comentario });
  }

  // --- Catálogos y estado ---
  empleados(activo = true): Promise<EmpleadoResumen[]> {
    return this.api.get('/api/empleados', { activo });
  }

  sucursales(): Promise<Sucursal[]> {
    return this.api.get('/api/sucursales');
  }

  dispositivos(): Promise<Dispositivo[]> {
    return this.api.get('/api/dispositivos');
  }

  firmas(): Promise<FirmaEstado[]> {
    return this.api.get('/api/acuerdos/firmas');
  }

  incidenciasPorAprobar(): Promise<unknown[]> {
    return this.api.get('/api/incidencias', { estado: 'SOLICITADA' });
  }
}
