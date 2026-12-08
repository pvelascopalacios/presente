export interface PortalEmpleado {
  numero: string;
  nombre: string;
  nombreCorto: string;
  empresa: string;
  sucursal: string | null;
  puesto: string | null;
  fechaIngreso: string;
}

export interface PortalSesion {
  token: string;
  expiraEn: string;
  empleado: PortalEmpleado;
}

export interface PortalDia {
  fecha: string;
  estado: string;
  turno: string | null;
  entrada: string | null;
  salida: string | null;
  minutosTrabajados: number;
  minutosRetardo: number;
  minutosExtra: number;
  incidencia: string | null;
  aclaracionPendiente: boolean;
}

export interface PortalSemana {
  desde: string;
  hasta: string;
  minutosTrabajados: number;
  retardos: number;
  minutosExtra: number;
  faltas: number;
  dias: PortalDia[];
}

export interface PortalIncidencia {
  incidenciaId: number;
  tipo: string;
  fechaInicio: string;
  fechaFin: string;
  diasLaborables: number;
  estado: string;
}

export interface PortalVacaciones {
  disponibles: number;
  enTramite: number;
  tomados: number;
  ganados: number;
  aniosCumplidos: number;
  proximoAniversario: string;
  diasProximoPeriodo: number;
  vacaciones: PortalIncidencia[];
}

/** tipo: INCIDENCIA o ACLARACION. estado: EN_REVISION, APROBADA, RECHAZADA, CANCELADA o RESPONDIDA. */
export interface PortalSolicitud {
  tipo: 'INCIDENCIA' | 'ACLARACION';
  id: number;
  titulo: string;
  desde: string;
  hasta: string;
  dias: number;
  estado: string;
  detalle: string | null;
  respuesta: string | null;
  creadoEn: string;
  cancelable: boolean;
}

export interface PortalResumen {
  empleado: PortalEmpleado;
  hoy: PortalDia | null;
  semana: PortalSemana;
  vacaciones: PortalVacaciones;
  solicitudes: PortalSolicitud[];
}

export interface PortalTipo {
  tipoIncidenciaId: number;
  nombre: string;
  requiereFolio: boolean;
  descuentaVacaciones: boolean;
}

export interface PortalInvitacion {
  nombre: string;
  numero: string;
  empresa: string;
}
