import { inject, Injectable } from '@angular/core';
import { ApiHttpService } from '../api/api-http.service';
import { ApiResponse } from '../api/api.models';

/** Acceso de un empleado a su portal. estado: SIN_ACCESO, INVITADO, ACTIVO o DESACTIVADO. */
export interface AccesoPortal {
  estado: 'SIN_ACCESO' | 'INVITADO' | 'ACTIVO' | 'DESACTIVADO';
  invitacionExpira: string | null;
  activadoEn: string | null;
  ultimoAcceso: string | null;
}

export interface InvitacionPortal {
  liga: string;
  expira: string;
  nombre: string;
  telefono: string | null;
}

export interface Aclaracion {
  aclaracionId: number;
  empleadoId: number;
  numeroEmpleado: string;
  nombre: string;
  fecha: string;
  mensaje: string;
  estado: 'PENDIENTE' | 'RESPONDIDA';
  respuesta: string | null;
  creadoEn: string;
  respondidoEn: string | null;
}

/** Lado de RH del portal del empleado: invitar, quitar acceso y contestar aclaraciones. */
@Injectable({ providedIn: 'root' })
export class PortalRhApi {
  private readonly api = inject(ApiHttpService);

  acceso(empleadoId: number): Promise<AccesoPortal> {
    return this.api.get(`/api/empleados/${empleadoId}/portal`);
  }

  invitar(empleadoId: number): Promise<ApiResponse<InvitacionPortal>> {
    return this.api.postRaw(`/api/empleados/${empleadoId}/portal/invitacion`, {});
  }

  quitar(empleadoId: number): Promise<ApiResponse<void>> {
    return this.api.deleteRaw(`/api/empleados/${empleadoId}/portal`);
  }

  aclaraciones(estado?: 'PENDIENTE' | 'RESPONDIDA'): Promise<Aclaracion[]> {
    return this.api.get('/api/aclaraciones', estado ? { estado } : undefined);
  }

  responder(id: number, respuesta: string): Promise<ApiResponse<void>> {
    return this.api.postRaw(`/api/aclaraciones/${id}/responder`, { respuesta });
  }
}

/** Liga de WhatsApp con el mensaje de invitación (al teléfono del empleado si lo hay). */
export function ligaWhatsApp(inv: InvitacionPortal, empresa: string): string {
  const nombre = inv.nombre.split(' ')[0];
  const texto =
    `Hola ${nombre}, ya puedes ver tus checadas, tus vacaciones y pedir permisos desde tu celular en el portal de ${empresa}.\n\n` +
    `Entra aquí para crear tu contraseña (la liga sirve 3 días y una sola vez):\n${inv.liga}`;
  const tel = (inv.telefono ?? '').replace(/\D/g, '');
  const numero = tel.length === 10 ? '52' + tel : tel;
  return numero ? `https://wa.me/${numero}?text=${encodeURIComponent(texto)}` : `https://wa.me/?text=${encodeURIComponent(texto)}`;
}
