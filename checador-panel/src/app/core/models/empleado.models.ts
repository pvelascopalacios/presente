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
  /** Registro patronal propio (null = el de su sucursal). */
  registroPatronalId: number | null;
  /** El que le toca (el suyo o el de su sucursal), con su razón social. */
  registroPatronal: string | null;
  razonSocial: string | null;
  rfcPatron: string | null;
  nss: string | null;
  curp: string | null;
  rfc: string | null;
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
  registroPatronalId: number | null;
  nss: string | null;
  curp: string | null;
  rfc: string | null;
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
  /** FIJA: se descuenta comidaMin. CHECADA: se checa salida y regreso de comida. Servidores anteriores no lo mandan. */
  comidaModo?: 'FIJA' | 'CHECADA';
  comidaToleranciaMin?: number;
  /** "13:00:00" */
  comidaDesde?: string | null;
  comidaHasta?: string | null;
  /** FIJO (entrada y salida), DIA (horas al día con rango de entrada) o SEMANA (horas a la semana). */
  horarioTipo?: HorarioTipo;
  /** Por día: hasta qué hora se entra sin retardo ("10:00:00"). */
  entradaHasta?: string | null;
  minutosDia?: number | null;
  minutosSemana?: number | null;
  /** "08:00–17:00", "flexible 8 h/día, entra 08:00–10:00" o "flexible 46 h/semana". */
  horario?: string;
}

export type HorarioTipo = 'FIJO' | 'DIA' | 'SEMANA';

/** Turno fijo (turnoId/turno) o grupo de un rol rotativo (rolGrupoId/rol/grupo; turnoId null). */
export interface Asignacion {
  empleadoTurnoId: number;
  empleadoId: number;
  turnoId: number | null;
  turno: string | null;
  vigenteDesde: string;
  vigenteHasta: string | null;
  vigenteHoy: boolean;
  rolGrupoId: number | null;
  rolId: number | null;
  rol: string | null;
  grupo: string | null;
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

// --- Importación masiva desde Excel ---

export type EstadoFilaImportacion = 'LISTA' | 'AVISO' | 'ERROR';

export interface FilaImportacion {
  fila: number;
  estado: EstadoFilaImportacion;
  numero: string;
  nombre: string;
  sucursal: string;
  area: string;
  puesto: string;
  turno: string;
  mensajes: string[];
  /** Valores originales de la fila, por título de columna. */
  original: Record<string, string>;
}

export interface RevisionImportacion {
  total: number;
  listas: number;
  conAviso: number;
  conError: number;
  filas: FilaImportacion[];
}

export interface ResultadoImportacion {
  agregados: number;
  omitidas: number;
  conTurno: number;
  pinsAsignados: number;
  faltaRostro: number;
  areasCreadas: string[];
  puestosCreados: string[];
  empleadoIds: number[];
  /** PDF en base64 con los PIN asignados; solo viene una vez. */
  pinsPdf: string | null;
  pinsPdfNombre: string | null;
}
