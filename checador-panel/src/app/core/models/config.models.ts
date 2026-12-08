/** Turnos, festivos, tablets y catálogos de configuración (1:1 con los DTO del backend). */

import { Dispositivo, ZonaChecado } from './panel.models';

export interface TurnoRequest {
  nombre: string;
  /** "09:00" */
  horaEntrada: string;
  horaSalida: string;
  toleranciaMin: number;
  comidaMin: number;
  /** ISO: 1 = lunes … 7 = domingo. */
  diasLaborables: number[];
  /** Ausente = no cambia (al crear: se descuenta fija). */
  comidaModo?: 'FIJA' | 'CHECADA';
  comidaToleranciaMin?: number;
  /** "13:00" */
  comidaDesde?: string | null;
  comidaHasta?: string | null;
  /** Ausente = FIJO. */
  horarioTipo?: 'FIJO' | 'DIA' | 'SEMANA';
  /** Por día: hasta qué hora se entra sin retardo; horaEntrada es desde cuándo. */
  entradaHasta?: string | null;
  minutosDia?: number | null;
  minutosSemana?: number | null;
}

export interface DiaFestivo {
  diaFestivoId: number;
  fecha: string;
  descripcion: string;
  sucursalId: number | null;
}

export interface DiaFestivoRequest {
  fecha: string;
  descripcion: string;
  sucursalId: number | null;
}

export interface CodigoVinculacion {
  dispositivo: Dispositivo;
  codigoVinculacion: string;
  expira: string;
}

export interface DispositivoRequest {
  codigo: string;
  nombre: string | null;
  sucursalId: number;
  tipo: 'TABLET' | 'CUADRILLA';
}

export interface SucursalRequest {
  nombre: string;
  direccion: string | null;
  zonaHoraria: string | null;
  /** Registro patronal por defecto de su gente; null = sin capturar. */
  registroPatronalId: number | null;
  /** Zona de checado; null o ausente = no cambia. */
  zona?: ZonaChecado | null;
}

export interface AreaRequest {
  nombre: string;
  jefeEmpleadoId: number | null;
}

export interface TipoIncidenciaRequest {
  clave: string;
  nombre: string;
  conGoce: boolean;
  descuentaVacaciones: boolean;
  requiereFolio: boolean;
  activo: boolean;
}

export interface Acuerdo {
  acuerdoVersionId: number;
  version: string;
  titulo: string;
  texto: string;
  textoHash: string;
  vigenteDesde: string;
  vigente: boolean;
  creadoEn: string;
}

export interface AcuerdoRequest {
  version: string;
  titulo: string;
  texto: string;
  vigenteDesde: string;
}

export interface Empresa {
  empresaId: number;
  clave: string;
  razonSocial: string;
  nombreComercial: string | null;
  rfc: string | null;
  zonaHoraria: string;
  avisoPrivacidadUrl: string | null;
  actualizadoEn: string;
}

export interface EmpresaRequest {
  razonSocial: string;
  nombreComercial: string | null;
  rfc: string | null;
  zonaHoraria: string;
  avisoPrivacidadUrl: string | null;
}

/** Jornada máxima semanal por año (reforma LFT, DOF 01/05/2026). Solo para la vista previa del formulario: el backend valida con su tabla. */
export const JORNADA_MAX_POR_ANIO: ReadonlyArray<{ desde: string; horas: number }> = [
  { desde: '2026-05-01', horas: 48 },
  { desde: '2027-01-01', horas: 46 },
  { desde: '2028-01-01', horas: 44 },
  { desde: '2029-01-01', horas: 42 },
  { desde: '2030-01-01', horas: 40 },
];

/** Zonas horarias de México para el selector de sucursal. */
export const ZONAS_MX: ReadonlyArray<{ id: string; nombre: string }> = [
  { id: 'America/Mexico_City', nombre: 'Centro (CDMX, Oaxaca, Guadalajara)' },
  { id: 'America/Monterrey', nombre: 'Centro (Monterrey)' },
  { id: 'America/Merida', nombre: 'Centro (Mérida)' },
  { id: 'America/Cancun', nombre: 'Sureste (Quintana Roo)' },
  { id: 'America/Chihuahua', nombre: 'Pacífico/Centro (Chihuahua)' },
  { id: 'America/Mazatlan', nombre: 'Pacífico (Sinaloa, Nayarit, BCS)' },
  { id: 'America/Hermosillo', nombre: 'Pacífico sin horario de verano (Sonora)' },
  { id: 'America/Tijuana', nombre: 'Noroeste (Baja California)' },
];
