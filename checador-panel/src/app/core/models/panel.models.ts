/** Tipos que corresponden 1:1 con los DTO del backend. */

export type EstadoEnVivo = 'DENTRO' | 'SALIO' | 'POR_LLEGAR' | 'SIN_LLEGAR' | 'INCIDENCIA' | 'DESCANSO' | 'FESTIVO' | 'SIN_TURNO';

export interface EnVivoEmpleado {
  empleadoId: number;
  numeroEmpleado: string;
  nombre: string;
  estado: EstadoEnVivo;
  incidencia: string | null;
  horaTurno: string | null;
  entrada: string | null;
  salida: string | null;
  minutosHoy: number;
  minutosRetardo: number;
  minutosExtraSemana: number;
  extraMaxSemanal: number;
  porcentajeTopeExtra: number;
}

export interface EnVivo {
  fecha: string;
  hora: string;
  dentro: number;
  salieron: number;
  porLlegar: number;
  sinLlegar: number;
  conIncidencia: number;
  retardos: number;
  alertasAbiertas: number;
  empleados: EnVivoEmpleado[];
}

export type TipoAlerta =
  | 'EXTRA_CERCA_LIMITE'
  | 'EXTRA_SEMANAL_EXCEDIDA'
  | 'EXTRA_FUERA_DE_LEY'
  | 'DIAS_EXTRA_EXCEDIDOS'
  | 'EXTRA_DIARIA_EXCEDIDA'
  | 'JORNADA_DIARIA_EXCEDIDA'
  | 'SIN_SALIDA';

export interface Alerta {
  alertaId: number;
  empleadoId: number;
  numeroEmpleado: string;
  nombre: string;
  tipo: TipoAlerta;
  semanal: boolean;
  fechaReferencia: string;
  detalle: string;
  valor: number | null;
  limite: number | null;
  estado: 'ABIERTA' | 'ATENDIDA' | 'SIN_EFECTO';
  nota: string | null;
  atendidaEn: string | null;
  creadoEn: string;
}

export type EstadoRevision = 'AUTOMATICA' | 'POR_REVISAR' | 'CONFIRMADA' | 'RECHAZADA';

export interface Checada {
  checadaId: number;
  folio: string;
  empleadoId: number;
  numeroEmpleado: string;
  empleado: string;
  tipo: 'ENTRADA' | 'SALIDA';
  metodo: 'FACIAL' | 'PIN' | 'CORRECCION';
  tsChecada: string;
  fechaLocal: string;
  horaLocal: string;
  sinConexion: boolean;
  dispositivo: string | null;
  estadoRevision: EstadoRevision;
  motivoRevision: string | null;
  anulada: boolean;
  fotoUrl: string | null;
  /** Similitud del rostro (0 a 1) calculada por la tablet; null si no fue por rostro. */
  scoreRostro: number | null;
  /** Corrección que generó esta checada (método CORRECCION). */
  correccionId: number | null;
  /** Si el trabajador ya vio la corrección en la tablet: DE_ACUERDO, DESACUERDO, ACLARADO o PENDIENTE. */
  enterado: 'DE_ACUERDO' | 'DESACUERDO' | 'ACLARADO' | 'PENDIENTE' | null;
  /** Se hizo desde el celular personal del empleado (checada móvil). */
  movil: boolean;
  /** Dónde se hizo la checada móvil; null si fue en tablet o el celular no tuvo ubicación. */
  ubicacion: UbicacionChecada | null;
  /** Cuándo llegó al servidor (si se hizo sin señal, después de la hora de la checada). */
  tsServidor: string | null;
  horaServidorLocal: string | null;
}

export interface UbicacionChecada {
  latitud: number;
  longitud: number;
  precisionM: number | null;
  direccion: string | null;
}

/** Reglas del reconocimiento facial: desde `coincidencia` es automática; entre `dudoso` y `coincidencia`, por revisar. */
export interface UmbralesRostro {
  coincidencia: number;
  dudoso: number;
  suplantacion: number;
  modelo: string;
}

/** Checada sin conexión que el servidor rechazó al sincronizar (la tablet ya la descartó). */
export interface ChecadaRechazada {
  checadaRechazadaId: number;
  metodo: 'PIN' | 'FACIAL';
  empleadoId: number | null;
  empleado: string | null;
  numeroEmpleado: string | null;
  sucursal: string;
  dispositivo: string;
  tsDispositivo: string;
  /** "2026-11-20T08:15" en la zona de la sucursal. */
  fechaHoraLocal: string;
  motivo: string;
  fotoUrl: string | null;
  estado: 'PENDIENTE' | 'CORREGIDA' | 'DESCARTADA';
  nota: string | null;
  atendidaEn: string | null;
}

export interface Correccion {
  correccionId: number;
  empleadoId: number;
  empleado: string;
  tipo: 'ALTA' | 'ANULACION';
  checadaId: number | null;
  folioAnulado: string | null;
  tipoChecada: 'ENTRADA' | 'SALIDA' | null;
  tsPropuesto: string | null;
  fechaHoraLocal: string | null;
  motivo: string;
  estado: 'SOLICITADA' | 'APROBADA' | 'RECHAZADA';
  creadoEn: string;
  resueltoEn: string | null;
  comentarioResolucion: string | null;
  folioGenerado: string | null;
  /** Quién la hizo (nombre del contador o correo del usuario). */
  solicitadoPor: string | null;
  /** Folio de la checada que reemplazó (corrección de hora directa). */
  folioReemplazado: string | null;
}

export interface Verificacion {
  total: number;
  integra: boolean;
  primerFolioInvalido: number | null;
  detalle: string | null;
}

export interface Dispositivo {
  dispositivoId: number;
  codigo: string;
  nombre: string;
  sucursalId: number;
  sucursal: string;
  vinculado: boolean;
  vinculadoEn: string | null;
  enLinea: boolean;
  ultimaConexion: string | null;
  versionApp: string | null;
  bateria: number | null;
  pendientesCola: number | null;
  activo: boolean;
  /** TABLET (fija en la entrada) o CUADRILLA (celular que va con un equipo de trabajo; guarda ubicación). */
  tipo: 'TABLET' | 'CUADRILLA';
  /** RENTA (rentado por el proveedor) o PROPIO (lo compró la empresa). Lo define el proveedor. */
  propiedad: 'RENTA' | 'PROPIO';
}

export interface Sucursal {
  sucursalId: number;
  nombre: string;
  direccion: string | null;
  zonaHoraria: string | null;
  activo: boolean;
}

export interface EmpleadoResumen {
  empleadoId: number;
  numeroEmpleado: string;
  nombreCompleto: string;
  sucursal: string;
  area: string | null;
  puesto: string | null;
  activo: boolean;
}

export interface FirmaEstado {
  empleadoId: number;
  numeroEmpleado: string;
  empleado: string;
  firmado: boolean;
  firmadoEn: string | null;
}
