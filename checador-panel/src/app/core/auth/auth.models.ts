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
}

export interface Sesion {
  accessToken: string;
  refreshToken: string;
  expiraEnSegundos: number;
  usuario: UsuarioSesion;
}
