/** Modelos del acceso de contadores externos (fuera de una empresa). */

export interface Contador {
  contadorId: number;
  nombre: string;
  correo: string;
  /** Entró con contraseña temporal: debe cambiarla antes de entrar a una empresa. */
  debeCambiarPassword: boolean;
}

export interface SesionContador {
  accessToken: string;
  expiraEnSegundos: number;
  contador: Contador;
}

export interface EmpresaCliente {
  empresaId: number;
  clave: string;
  nombre: string;
  /** false: el panel de la empresa está pausado. */
  activo: boolean;
  empleados: number;
  sucursales: number;
  checadasHoy: number;
  porRevisar: number;
  rechazadas: number;
  ultimaChecada: string | null;
}

export type TipoDescarga = 'checadas' | 'asistencia' | 'concentrado' | 'horas-extra';
