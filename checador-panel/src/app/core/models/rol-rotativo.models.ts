/** Roles rotativos (1:1 con RolRotativoDtos del backend). */
export type TipoRol = 'DIAS' | 'SEMANAS';

/** turnoId null = descanso. */
export interface PasoRol {
  posicion: number;
  turnoId: number | null;
  turno: string | null;
  horario: string | null;
}

export interface GrupoRol {
  grupoId: number;
  nombre: string;
  fechaInicio: string;
  activo: boolean;
  personas: number;
}

export interface RolRotativo {
  rolId: number;
  nombre: string;
  tipo: TipoRol;
  activo: boolean;
  pasos: PasoRol[];
  grupos: GrupoRol[];
  personas: number;
  tiene24Horas: boolean;
}

export interface GrupoRolRequest {
  grupoId: number | null;
  nombre: string;
  fechaInicio: string;
  activo: boolean;
}

export interface RolRotativoRequest {
  nombre: string;
  tipo: TipoRol;
  pasos: (number | null)[];
  grupos: GrupoRolRequest[];
}
