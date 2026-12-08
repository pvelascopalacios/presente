/** Usuarios del panel (1:1 con los DTO del backend). */
import { Alcance, Permiso, Plantilla } from '../auth/permisos';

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
  /** ADMINISTRADOR para ADMIN_RH; para el usuario con permisos, su plantilla. */
  plantilla: Plantilla | 'ADMINISTRADOR' | null;
  permisos: Permiso[];
  alcance: Alcance;
  sucursales: number[];
  sucursalesNombres: string[];
  /** Titular de la cuenta: nadie lo desactiva ni le cambia rol, datos o contraseña. */
  titular: boolean;
  /** Se le ofreció la titularidad y no ha contestado. */
  titularPendiente: boolean;
}

/** Titular de la cuenta y la transferencia pendiente, si la hay (GET /api/usuarios/titular). */
export interface TitularCuenta {
  titularId: number | null;
  titularCorreo: string | null;
  desde: string | null;
  pendienteId: number | null;
  pendienteCorreo: string | null;
  pendienteDesde: string | null;
  soyTitular: boolean;
  soyPendiente: boolean;
}

export interface UsuarioRequest {
  correo: string;
  rol: RolPanel;
  empleadoId: number | null;
  plantilla?: Plantilla;
  permisos?: Permiso[];
  alcance?: Alcance;
  sucursales?: number[];
}

/** Se muestra una sola vez. */
export interface ContrasenaTemporal {
  usuario: UsuarioPanel;
  contrasenaTemporal: string;
}
