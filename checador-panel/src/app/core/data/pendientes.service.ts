import { PortalRhApi } from './portal-rh.api';
import { inject, Injectable, signal } from '@angular/core';
import { AuthService } from '../auth/auth.service';
import { PanelApi } from './panel.api';
import { PrivacidadApi } from './privacidad.api';

export interface Pendientes {
  checadasPorRevisar: number;
  checadasRechazadas: number;
  correccionesPorAprobar: number;
  /** Correcciones que el trabajador objetó en la tablet y RH no ha aclarado. */
  desacuerdos: number;
  incidenciasPorAprobar: number;
  alertasAbiertas: number;
  sinAcuerdo: number;
  /** Aclaraciones que mandaron los empleados desde su portal y nadie ha contestado. */
  aclaraciones: number;
}

const VACIO: Pendientes = {
  checadasPorRevisar: 0,
  checadasRechazadas: 0,
  correccionesPorAprobar: 0,
  desacuerdos: 0,
  incidenciasPorAprobar: 0,
  alertasAbiertas: 0,
  sinAcuerdo: 0,
  aclaraciones: 0,
};

/**
 * Contadores de pendientes de RH (insignias del menú y tarjeta del tablero).
 * Las pantallas llaman refrescar() después de resolver algo para que el menú se actualice al instante.
 */
@Injectable({ providedIn: 'root' })
export class PendientesService {
  private readonly api = inject(PanelApi);
  private readonly auth = inject(AuthService);
  private readonly privacidad = inject(PrivacidadApi);
  private readonly portalRh = inject(PortalRhApi);

  readonly valores = signal<Pendientes>(VACIO);

  async refrescar(): Promise<void> {
    const rh = this.auth.esRh();
    const [porRevisar, rechazadas, correcciones, incidencias, alertas, firmas, desacuerdos, aclaraciones] = await Promise.all([
      rh ? this.api.checadasPorRevisar().catch(() => []) : Promise.resolve([]),
      rh ? this.api.checadasRechazadas().catch(() => []) : Promise.resolve([]),
      this.auth.puede('CHECADAS_APROBAR') && !this.auth.esContador()
        ? this.api.correcciones('SOLICITADA').catch(() => [])
        : Promise.resolve([]),
      this.auth.puede('INCIDENCIAS_VER') ? this.api.incidenciasPorAprobar().catch(() => []) : Promise.resolve([]),
      this.auth.puede('CHECADAS_VER') ? this.api.alertas('ABIERTA').catch(() => []) : Promise.resolve([]),
      rh ? this.api.firmas().catch(() => []) : Promise.resolve([]),
      rh ? this.privacidad.desacuerdos().catch(() => []) : Promise.resolve([]),
      this.auth.puede('ACLARACIONES_CONTESTAR') && !this.auth.esContador()
        ? this.portalRh.aclaraciones('PENDIENTE').catch(() => [])
        : Promise.resolve([]),
    ]);
    this.valores.set({
      checadasPorRevisar: porRevisar.length,
      checadasRechazadas: rechazadas.length,
      correccionesPorAprobar: correcciones.length,
      desacuerdos: desacuerdos.length,
      incidenciasPorAprobar: incidencias.length,
      alertasAbiertas: alertas.length,
      sinAcuerdo: firmas.filter((f) => !f.firmado).length,
      aclaraciones: aclaraciones.length,
    });
  }
}
