/** Jornadas, semanas e incidencias (1:1 con los DTO del backend). */

export type EstadoJornada =
  | 'COMPLETA'
  | 'EN_CURSO'
  | 'SIN_SALIDA'
  | 'PENDIENTE'
  | 'FALTA'
  | 'DESCANSO'
  | 'FESTIVO'
  | 'DESCANSO_TRABAJADO'
  | 'FESTIVO_TRABAJADO'
  | 'SIN_TURNO'
  | 'INCIDENCIA';

export interface JornadaDia {
  empleadoId: number;
  numeroEmpleado: string;
  nombre: string;
  fecha: string;
  estado: EstadoJornada;
  incidencia: string | null;
  turno: string | null;
  entrada: string | null;
  salida: string | null;
  checadas: number;
  minutosTrabajados: number;
  minutosComida: number;
  minutosOrdinarios: number;
  minutosExtra: number;
  minutosDescansoTrabajado: number;
  minutosRetardo: number;
  minutosSalidaAnticipada: number;
  trabajado: string;
  horasExtra: number;
}

export interface LimitesLft {
  vigenteDesde: string;
  jornadaMaxSemanal: number;
  extraMaxSemanal: number;
  extraMaxHorasDia: number;
  extraMaxDiasSemana: number;
  excedenteMaxSemanal: number;
  jornadaTotalMaxDia: number;
}

export interface Semana {
  empleadoId: number;
  numeroEmpleado: string;
  nombre: string;
  lunes: string;
  domingo: string;
  diasTrabajados: number;
  faltas: number;
  retardos: number;
  diasConExtra: number;
  minutosTrabajados: number;
  minutosOrdinarios: number;
  minutosExtra: number;
  minutosExtraDobles: number;
  minutosExtraTriples: number;
  minutosExtraFueraDeLey: number;
  minutosDescansoTrabajado: number;
  horasExtra: number;
  porcentajeTopeExtra: number;
  limites: LimitesLft;
  dias: JornadaDia[];
}

export type EstadoIncidencia = 'SOLICITADA' | 'APROBADA' | 'RECHAZADA' | 'CANCELADA';

export interface Incidencia {
  incidenciaId: number;
  empleadoId: number;
  numeroEmpleado: string;
  nombre: string;
  tipoIncidenciaId: number;
  tipo: string;
  claveTipo: string;
  conGoce: boolean;
  fechaInicio: string;
  fechaFin: string;
  diasLaborables: number;
  folio: string | null;
  motivo: string;
  estado: EstadoIncidencia;
  creadoEn: string;
  resueltoEn: string | null;
  comentarioResolucion: string | null;
  canceladoEn: string | null;
  motivoCancelacion: string | null;
}

export interface TipoIncidencia {
  tipoIncidenciaId: number;
  clave: string;
  nombre: string;
  conGoce: boolean;
  descuentaVacaciones: boolean;
  requiereFolio: boolean;
  activo: boolean;
}

export interface Vacaciones {
  empleadoId: number;
  numeroEmpleado: string;
  nombre: string;
  fechaIngreso: string;
  aniosCumplidos: number;
  ganados: number;
  ajustes: number;
  tomados: number;
  enTramite: number;
  disponibles: number;
  proximoAniversario: string;
  diasProximoPeriodo: number;
  periodos: { anio: number; cumplido: string; dias: number }[];
  vacaciones: Incidencia[];
  ajustesDetalle: { ajusteId: number; dias: number; motivo: string; creadoEn: string }[];
}
