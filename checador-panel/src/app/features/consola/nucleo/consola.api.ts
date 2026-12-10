import { inject, Injectable } from '@angular/core';
import { ApiHttpService } from '../../../core/api/api-http.service';
import { ApiResponse } from '../../../core/api/api.models';
import {
  AccesoContador,
  AccesoRh,
  ContadorCambio,
  ContadorConsola,
  EmpresaNombre,
  ConfiguracionConsola,
  EmpresaConsola,
  EmpresaCreada,
  EmpresaDetalle,
  NuevaEmpresa,
  PagoNuevo,
  Propiedad,
  AccesoMiembro,
  ActividadConsola,
  AdminConsola,
  MiembroCambio,
  MiembroConsola,
  CobradoMes,
  SuscripcionCambio,
  SolicitudCambio,
  SolicitudConsola,
} from './consola.models';

@Injectable({ providedIn: 'root' })
export class ConsolaApi {
  private readonly api = inject(ApiHttpService);
  private config: Promise<ConfiguracionConsola> | null = null;

  configuracion(): Promise<ConfiguracionConsola> {
    if (!this.config) {
      this.config = this.api.get<ConfiguracionConsola>('/api/consola/configuracion');
      this.config.catch(() => (this.config = null));
    }
    return this.config;
  }

  empresas(): Promise<EmpresaConsola[]> {
    return this.api.get('/api/consola/empresas');
  }

  detalle(id: number): Promise<EmpresaDetalle> {
    return this.api.get(`/api/consola/empresas/${id}`);
  }

  async claveDisponible(clave: string): Promise<boolean> {
    const r = await this.api.get<{ disponible: boolean }>('/api/consola/empresas/clave-disponible', { clave });
    return r.disponible;
  }

  crear(body: NuevaEmpresa): Promise<ApiResponse<EmpresaCreada>> {
    return this.api.postRaw('/api/consola/empresas', body);
  }

  cambiarSuscripcion(id: number, body: SuscripcionCambio): Promise<ApiResponse<EmpresaDetalle>> {
    return this.api.putRaw(`/api/consola/empresas/${id}/suscripcion`, body);
  }

  /** Rentado o propio del cliente; la renta del mes se recalcula con los rentados. */
  propiedadEquipo(id: number, dispositivoId: number, propiedad: Propiedad): Promise<ApiResponse<EmpresaDetalle>> {
    return this.api.putRaw(`/api/consola/empresas/${id}/equipos/${dispositivoId}/propiedad`, { propiedad });
  }

  /** "Ya revisé": deja de avisar que lo capturado no coincide con los equipos rentados. */
  confirmarEquipos(id: number): Promise<ApiResponse<EmpresaDetalle>> {
    return this.api.postRaw(`/api/consola/empresas/${id}/equipos/confirmar`);
  }

  registrarPago(id: number, body: PagoNuevo): Promise<ApiResponse<EmpresaDetalle>> {
    return this.api.postRaw(`/api/consola/empresas/${id}/pagos`, body);
  }

  suspender(id: number): Promise<ApiResponse<EmpresaDetalle>> {
    return this.api.postRaw(`/api/consola/empresas/${id}/suspender`);
  }

  reactivar(id: number): Promise<ApiResponse<EmpresaDetalle>> {
    return this.api.postRaw(`/api/consola/empresas/${id}/reactivar`);
  }

  /** Cobrado por mes, últimos 6 meses (tendencia del ingreso). */
  cobrado(): Promise<CobradoMes[]> {
    return this.api.get('/api/consola/cobrado');
  }

  // ---- Equipo de la consola (solo Dueño) ----

  yo(): Promise<AdminConsola> {
    return this.api.get('/api/consola/auth/yo');
  }

  equipo(): Promise<MiembroConsola[]> {
    return this.api.get('/api/consola/equipo');
  }

  crearMiembro(body: MiembroCambio): Promise<ApiResponse<AccesoMiembro>> {
    return this.api.postRaw('/api/consola/equipo', body);
  }

  actualizarMiembro(id: number, body: MiembroCambio): Promise<ApiResponse<MiembroConsola>> {
    return this.api.putRaw(`/api/consola/equipo/${id}`, body);
  }

  restablecerMiembro(id: number): Promise<ApiResponse<AccesoMiembro>> {
    return this.api.postRaw(`/api/consola/equipo/${id}/restablecer`);
  }

  actividad(): Promise<ActividadConsola[]> {
    return this.api.get('/api/consola/actividad');
  }

  contadores(): Promise<ContadorConsola[]> {
    return this.api.get('/api/consola/contadores');
  }

  empresasParaContador(): Promise<EmpresaNombre[]> {
    return this.api.get('/api/consola/contadores/empresas');
  }

  crearContador(body: ContadorCambio): Promise<ApiResponse<AccesoContador>> {
    return this.api.postRaw('/api/consola/contadores', body);
  }

  actualizarContador(id: number, body: ContadorCambio): Promise<ApiResponse<ContadorConsola>> {
    return this.api.putRaw(`/api/consola/contadores/${id}`, body);
  }

  restablecerContador(id: number): Promise<ApiResponse<AccesoContador>> {
    return this.api.postRaw(`/api/consola/contadores/${id}/restablecer`);
  }

  restablecerRh(id: number): Promise<ApiResponse<AccesoRh>> {
    return this.api.postRaw(`/api/consola/empresas/${id}/restablecer-rh`);
  }

  reasignarTitular(id: number, usuarioId: number, motivo: string): Promise<ApiResponse<EmpresaDetalle>> {
    return this.api.postRaw(`/api/consola/empresas/${id}/titular`, { usuarioId, motivo });
  }

  // ---- Solicitudes del formulario de la página ----

  solicitudes(): Promise<SolicitudConsola[]> {
    return this.api.get('/api/consola/solicitudes');
  }

  solicitudesNuevas(): Promise<{ nuevas: number }> {
    return this.api.get('/api/consola/solicitudes/nuevas');
  }

  actualizarSolicitud(id: number, body: SolicitudCambio): Promise<ApiResponse<SolicitudConsola>> {
    return this.api.putRaw(`/api/consola/solicitudes/${id}`, body);
  }
}
