import { Alcance, Permiso, Plantilla } from './permisos';

/** CONTADOR: contador externo trabajando dentro de una de sus empresas cliente. */
export type Rol = 'ADMIN_RH' | 'JEFE_AREA' | 'EMPLEADO' | 'CONTADOR';

export interface UsuarioSesion {
  usuarioId: number;
  empresaId: number;
  empleadoId: number | null;
  correo: string;
  rol: Rol;
  /** Entró con una contraseña temporal: solo puede cambiarla hasta que lo haga. */
  debeCambiarPassword: boolean;
  /** Usuario con permisos (rol JEFE_AREA): su plantilla, lo que puede hacer y a quién ve. */
  plantilla?: Plantilla | null;
  permisos?: Permiso[];
  alcance?: Alcance;
}

export interface Sesion {
  accessToken: string;
  refreshToken: string;
  expiraEnSegundos: number;
  usuario: UsuarioSesion;
}
