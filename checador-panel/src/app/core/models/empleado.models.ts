/** Empleados, turnos, rostro y catálogos (1:1 con los DTO del backend). */

export type MetodoChecada = 'FACIAL' | 'PIN';

export interface Empleado {
  empleadoId: number;
  numeroEmpleado: string;
  nombre: string;
  apellidoPaterno: string;
  apellidoMaterno: string | null;
  nombreCompleto: string;
  correo: string | null;
  telefono: string | null;
  fechaIngreso: string;
  fechaBaja: string | null;
  sucursalId: number;
  sucursal: string;
  areaId: number | null;
  area: string | null;
  puestoId: number | null;
  puesto: string | null;
  jefeId: number | null;
  jefe: string | null;
  metodoChecada: MetodoChecada;
  tienePin: boolean;
  activo: boolean;
  /** Dado de baja: hasta cuándo se conservan checadas y fotos (art. 804 LFT). */
  conservarHasta: string | null;
  /** Ya pasó el plazo y las fotos siguen guardadas. */
  puedeDepurarFotos: boolean;
  fotosDepuradasEn: string | null;
}

export interface EmpleadoRequest {
  numeroEmpleado: string;
  nombre: string;
  apellidoPaterno: string;
  apellidoMaterno: string | null;
  correo: string | null;
  telefono: string | null;
  fechaIngreso: string;
  sucursalId: number;
  areaId: number | null;
  puestoId: number | null;
  jefeId: number | null;
  metodoChecada: MetodoChecada;
}

export interface Turno {
  turnoId: number;
  nombre: string;
  horaEntrada: string;
  horaSalida: string;
  cruzaMedianoche: boolean;
  toleranciaMin: number;
  comidaMin: number;
  minutosJornadaDia: number;
  /** Según el horario (art. 60 LFT). */
  tipoJornada: 'DIURNA' | 'NOCTURNA' | 'MIXTA';
  /** Máximo legal de la jornada ordinaria de ese tipo (art. 61). */
  maxMinutosDia: number;
  horasSemana: number;
  diasLaborables: number[];
  activo: boolean;
}

export interface Asignacion {
  empleadoTurnoId: number;
  empleadoId: number;
  turnoId: number;
  turno: string;
  vigenteDesde: string;
  vigenteHasta: string | null;
  vigenteHoy: boolean;
}

export interface RostroEstado {
  empleadoId: number;
  metodoChecada: MetodoChecada;
  consentimientoBiometrico: boolean;
  plantillas: number;
  modelo: string | null;
  ultimaAlta: string | null;
  angulos: string[];
}

export interface CodigoEnrolamiento {
  empleadoId: number;
  empleado: string;
  codigo: string;
  expira: string;
}

export interface Area {
  areaId: number;
  nombre: string;
  jefeEmpleadoId: number | null;
  activo: boolean;
}

export interface Puesto {
  puestoId: number;
  nombre: string;
  activo: boolean;
}

export interface Firma {
  empleadoId: number;
  numeroEmpleado: string;
  empleado: string;
  firmado: boolean;
  firmadoEn: string | null;
  metodoElegido: MetodoChecada | null;
  consentimientoBiometrico: boolean | null;
  hashFirma: string | null;
}
