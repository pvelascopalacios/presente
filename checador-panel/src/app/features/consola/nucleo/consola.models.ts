/** Modelos de la consola de administración (dueños del sistema). */

export type Plan = 'BASICO' | 'NEGOCIO' | 'PYME' | 'EMPRESA';
export type Periodicidad = 'MENSUAL' | 'ANUAL';
export type EstadoPago = 'AL_CORRIENTE' | 'POR_VENCER' | 'VENCIDO' | 'EN_PRUEBA' | 'SUSPENDIDA' | 'SIN_PLAN';
export type ConceptoPago = 'MENSUALIDAD' | 'ANUALIDAD' | 'INSTALACION' | 'OTRO';
export type MetodoPago = 'TRANSFERENCIA' | 'DEPOSITO' | 'EFECTIVO' | 'TARJETA' | 'OTRO';

export type RolConsola = 'DUENO' | 'COBRANZA' | 'SOPORTE' | 'VENTAS';
/** VER empresas · ALTA de empresas · COBRANZA (planes, pagos, equipos, suspender) · SOPORTE (acceso RH, contadoras) · EQUIPO (usuarios). */
export type PermisoConsola = 'VER' | 'ALTA' | 'COBRANZA' | 'SOPORTE' | 'EQUIPO';

export const ROL_TEXTO: Record<RolConsola, string> = {
  DUENO: 'Dueño',
  COBRANZA: 'Cobranza',
  SOPORTE: 'Soporte',
  VENTAS: 'Ventas',
};

export const ROL_DESCRIPCION: Record<RolConsola, string> = {
  DUENO: 'Todo, incluidos los usuarios de la consola.',
  COBRANZA: 'Planes, pagos, equipos rentados o propios, suspender y reactivar.',
  SOPORTE: 'Restablecer el acceso del titular y administrar contadoras.',
  VENTAS: 'Dar de alta empresas.',
};

export interface AdminConsola {
  adminId: number;
  nombre: string;
  correo: string;
  rol: RolConsola;
  permisos: PermisoConsola[];
  /** Usuario nuevo o con contraseña restablecida: debe cambiarla antes de usar la consola. */
  debeCambiarPassword: boolean;
}

export interface MiembroConsola {
  adminId: number;
  nombre: string;
  correo: string;
  rol: RolConsola;
  activo: boolean;
  bloqueado: boolean;
  pendienteActivar: boolean;
  ultimoAcceso: string | null;
  creadoEn: string;
}

export interface MiembroCambio {
  nombre: string;
  correo: string;
  rol: RolConsola;
  activo: boolean;
}

export interface AccesoMiembro {
  correo: string;
  contrasenaTemporal: string;
  direccion: string;
  miembro: MiembroConsola;
}

/** Lo cobrado en un mes (pagos registrados). mes: "2026-11". */
export interface CobradoMes {
  mes: string;
  monto: number;
  pagos: number;
}

export interface ActividadConsola {
  actividadId: number;
  fecha: string;
  admin: string;
  rol: RolConsola;
  accion: string;
  empresaId: number | null;
  empresa: string | null;
  detalle: string | null;
}

export interface SesionConsola {
  accessToken: string;
  expiraEnSegundos: number;
  admin: AdminConsola;
}

export interface Planes {
  basicoPrecio: number;
  basicoMax: number;
  negocioPrecio: number;
  negocioMax: number;
  pymePrecio: number;
  pymeMax: number;
  empresaPrecio: number;
  empresaIncluidos: number;
  empleadoExtra: number;
  tabletRenta: number;
  instalacion: number;
  mesesAnual: number;
}

export interface ConfiguracionConsola {
  planes: Planes;
  dominioBase: string;
}

export interface EmpresaConsola {
  empresaId: number;
  clave: string;
  direccionPanel: string;
  nombre: string;
  razonSocial: string;
  nombreComercial: string | null;
  rfc: string | null;
  zonaHoraria: string;
  activo: boolean;
  creadoEn: string;
  plan: Plan | null;
  tabletsRenta: number;
  periodicidad: Periodicidad | null;
  pruebaHasta: string | null;
  proximoCobro: string | null;
  suspensionAutomatica: boolean;
  diasGracia: number;
  suspendidaMotivo: 'FALTA_PAGO' | 'MANUAL' | null;
  suspendidaEn: string | null;
  empleados: number;
  limiteEmpleados: number | null;
  sucursales: number;
  tablets: number;
  tabletUltimaConexion: string | null;
  ultimoPago: string | null;
  adminCorreo: string | null;
  mensualidad: number;
  rentaTablets: number;
  totalMensual: number;
  estadoPago: EstadoPago;
  diasCobro: number | null;
  suspensionEl: string | null;
  /** Equipos activos propios del cliente (no se cobran). `tabletsRenta` son los rentados; `tablets`, todos. */
  equiposPropios: number;
  /** Número que se capturaba a mano; si no coincide con los rentados, se avisa una vez. */
  tabletsCapturadas: number;
}

export type TipoEquipo = 'TABLET' | 'CUADRILLA';
export type Propiedad = 'RENTA' | 'PROPIO';

export interface EquipoConsola {
  dispositivoId: number;
  codigo: string;
  nombre: string | null;
  sucursal: string;
  tipo: TipoEquipo;
  propiedad: Propiedad;
  activo: boolean;
  vinculado: boolean;
  ultimaConexion: string | null;
  pendientesCola: number | null;
}

export interface Pago {
  pagoId: number;
  fecha: string;
  monto: number;
  concepto: ConceptoPago;
  metodo: MetodoPago;
  referencia: string | null;
  cubreHasta: string | null;
  creadoEn: string;
}

export interface EmpresaDetalle {
  empresa: EmpresaConsola;
  pagos: Pago[];
  equipos: EquipoConsola[];
  titular: TitularConsola;
}

/** Titular de la cuenta de la empresa: el administrador que responde por ella. */
export interface TitularConsola {
  usuarioId: number | null;
  correo: string | null;
  desde: string | null;
  pendienteCorreo: string | null;
  pendienteDesde: string | null;
  /** Administradores de RH activos: a quién se le puede reasignar. */
  administradores: { usuarioId: number; correo: string }[];
  /** Cambios de titular (bitácora de la empresa), del más reciente al más viejo. */
  historial: { fecha: string; accion: string; detalle: string }[];
}

export interface NuevaEmpresa {
  clave: string;
  razonSocial: string;
  nombreComercial: string;
  rfc: string;
  zonaHoraria: string;
  sucursal: string;
  direccion: string;
  plan: Plan;
  tablets: number;
  periodicidad: Periodicidad;
  diasPrueba: number;
  primerCobro: string | null;
  nombreRh: string;
  correoRh: string;
  /** Desde este día se cuentan faltas y horas (antes: instalación y pruebas). */
  inicioOperacion: string | null;
}

export interface EmpresaCreada {
  empresa: EmpresaConsola;
  correoRh: string;
  contrasenaTemporal: string;
}

export interface SuscripcionCambio {
  plan: Plan;
  tablets: number;
  periodicidad: Periodicidad;
  proximoCobro: string;
  pruebaHasta: string | null;
  suspensionAutomatica: boolean;
  diasGracia: number;
  notas: string;
}

export interface PagoNuevo {
  fecha: string;
  monto: number;
  concepto: ConceptoPago;
  metodo: MetodoPago;
  referencia: string;
}

export interface AccesoRh {
  correo: string;
  contrasenaTemporal: string;
}

export const PLAN_TEXTO: Record<Plan, string> = { BASICO: 'Básico', NEGOCIO: 'Negocio', PYME: 'Pyme', EMPRESA: 'Empresa' };

export const ESTADO_PAGO: Record<EstadoPago, { texto: string; clase: string }> = {
  AL_CORRIENTE: { texto: 'Al corriente', clase: 'ok' },
  POR_VENCER: { texto: 'Por vencer', clase: 'aviso' },
  VENCIDO: { texto: 'Vencido', clase: 'error' },
  EN_PRUEBA: { texto: 'En prueba', clase: 'info' },
  SUSPENDIDA: { texto: 'Suspendida', clase: 'neutro' },
  SIN_PLAN: { texto: 'Sin plan', clase: 'lila' },
};

export const CONCEPTO_TEXTO: Record<ConceptoPago, string> = {
  MENSUALIDAD: 'Mensualidad',
  ANUALIDAD: 'Pago anual',
  INSTALACION: 'Instalación',
  OTRO: 'Otro',
};

export const METODO_TEXTO: Record<MetodoPago, string> = {
  TRANSFERENCIA: 'Transferencia',
  DEPOSITO: 'Depósito',
  EFECTIVO: 'Efectivo',
  TARJETA: 'Tarjeta',
  OTRO: 'Otro',
};

/** Plan que corresponde a un número de empleados (misma regla que PlanesProperties.sugerido). */
export function planPara(p: Planes, empleados: number): Plan {
  if (empleados <= p.basicoMax) {
    return 'BASICO';
  }
  if (empleados <= p.negocioMax) {
    return 'NEGOCIO';
  }
  return empleados <= p.pymeMax ? 'PYME' : 'EMPRESA';
}

/** Misma regla que el servidor (PlanesProperties): mensualidad sin tablets. */
export function mensualidad(p: Planes, plan: Plan, empleados: number): number {
  switch (plan) {
    case 'BASICO':
      return p.basicoPrecio;
    case 'NEGOCIO':
      return p.negocioPrecio;
    case 'PYME':
      return p.pymePrecio;
    default:
      return p.empresaPrecio + p.empleadoExtra * Math.max(0, empleados - p.empresaIncluidos);
  }
}

// ---- Contadores externos ----

export interface EmpresaNombre {
  empresaId: number;
  nombre: string;
  activo: boolean;
}

export interface ContadorConsola {
  contadorId: number;
  nombre: string;
  correo: string;
  activo: boolean;
  /** Aún no cambia su contraseña temporal. */
  pendienteActivar: boolean;
  bloqueado: boolean;
  ultimoAcceso: string | null;
  creadoEn: string;
  empresas: EmpresaNombre[];
}

export interface ContadorCambio {
  nombre: string;
  correo: string;
  activo?: boolean;
  empresaIds: number[];
}

export interface AccesoContador {
  correo: string;
  contrasenaTemporal: string;
  direccion: string;
  contador: ContadorConsola;
}

// ---- Solicitudes del formulario de presentechecador.mx ----

export type EstadoSolicitud = 'NUEVA' | 'CONTACTADA' | 'CLIENTE' | 'DESCARTADA';
export type MotivoSolicitud = 'DEMO' | 'PREGUNTA' | 'SOPORTE';

export interface SolicitudConsola {
  solicitudId: number;
  motivo: MotivoSolicitud;
  nombre: string;
  empresa: string;
  telefono: string;
  correo: string | null;
  empleados: string | null;
  mensaje: string | null;
  estado: EstadoSolicitud;
  nota: string | null;
  correoEnviado: boolean;
  creadaEn: string;
  actualizadaEn: string | null;
  actualizadaPor: string | null;
}

/** null = no cambia. */
export interface SolicitudCambio {
  estado?: EstadoSolicitud;
  nota?: string;
}
