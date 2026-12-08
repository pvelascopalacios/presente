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
  /** Comida checada: salida a comer y regreso ("14:02"); null si no hubo. Servidores anteriores no lo mandan. */
  comidaInicio?: string | null;
  comidaFin?: string | null;
  /** Minutos de más sobre la comida del turno (0 si estuvo dentro de la tolerancia). */
  minutosComidaExceso?: number;
  /** El turno pide checar la comida y solo checó entrada y salida. */
  comidaNoChecada?: boolean;
  /** Con aprobación de extra; null o ausente si la empresa no la pide. */
  extraEstado?: EstadoExtra | null;
  /** Lo aprobado para nómina (null mientras está por aprobar). */
  minutosExtraAprobados?: number | null;
}

export type EstadoExtra = 'POR_APROBAR' | 'APROBADA' | 'PARCIAL' | 'NO_AUTORIZADA';

/** Un día con tiempo extra, en la bandeja de aprobación. */
export interface DiaExtra {
  empleadoId: number;
  numeroEmpleado: string;
  nombre: string;
  fecha: string;
  turno: string | null;
  entrada: string | null;
  salida: string | null;
  minutosExtra: number;
  estado: EstadoExtra;
  minutosAprobados: number | null;
  motivo: string | null;
  revisadoPor: string | null;
  revisadoEn: string | null;
  /** Ya se había revisado sobre otros minutos y una corrección los cambió. */
  minutosAntes: number | null;
}

export interface RevisionExtra {
  empleadoId: number;
  fecha: string;
  minutosAprobados: number;
  motivo: string | null;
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
  /** Lo que va a nómina (con aprobación de extra, solo lo aprobado). */
  minutosExtraPagarDobles?: number;
  minutosExtraPagarTriples?: number;
  minutosExtraPorAprobar?: number;
  minutosExtraNoAutorizada?: number;
  /** Turno flexible por semana: meta de la semana (null en los demás). */
  minutosMetaSemana?: number | null;
  /** Lo que le falta (o le faltó) para la meta; informativo, no descuenta. */
  minutosFaltantes?: number;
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
  /** La pidió el propio empleado desde su portal. */
  desdePortal: boolean;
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
