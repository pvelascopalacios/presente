/** Usuarios del panel (1:1 con los DTO del backend). */

export type RolPanel = 'ADMIN_RH' | 'JEFE_AREA';

export interface UsuarioPanel {
  usuarioId: number;
  correo: string;
  rol: RolPanel;
  empleadoId: number | null;
  empleado: string | null;
  numeroEmpleado: string | null;
  /** Áreas activas cuyo jefe es su empleado (lo que ve un jefe de área). */
  areas: string[];
  personas: number;
  activo: boolean;
  bloqueadoHasta: string | null;
  debeCambiarPassword: boolean;
  ultimoAcceso: string | null;
  creadoEn: string;
  actualizadoEn: string;
  esYo: boolean;
}

export interface UsuarioRequest {
  correo: string;
  rol: RolPanel;
  empleadoId: number | null;
}

/** Se muestra una sola vez. */
export interface ContrasenaTemporal {
  usuario: UsuarioPanel;
  contrasenaTemporal: string;
}
