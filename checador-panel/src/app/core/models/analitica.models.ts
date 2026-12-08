/** Analítica de asistencia (GET /api/analitica). Horas en minutos; puntualidad en % (null = sin días con entrada). */
export type PeriodoAnalitica = 'ULTIMOS_6' | 'ULTIMOS_12' | 'ANIO';
export type AgruparAnalitica = 'SUCURSAL' | 'AREA';

export interface MesAnalitica {
  mes: string; // "2026-11"
  personas: number;
  diasConEntrada: number;
  puntuales: number;
  puntualidad: number | null;
  retardos: number;
  faltas: number;
  minutosExtra: number;
  personasConExtra: number;
}

export interface GrupoAnalitica {
  id: number | null;
  nombre: string;
  personas: number;
  puntualidad: number | null;
  retardos: number;
  faltas: number;
  minutosExtra: number;
}

export interface CeldaAnalitica {
  dia: number; // 1 = lunes … 7 = domingo
  hora: number;
  retardos: number;
}

export interface PersonaAnalitica {
  empleadoId: number;
  numero: string;
  nombre: string;
  sucursal: string | null;
  retardos: number;
  faltas: number;
  minutosRetardo: number;
}

export interface Analitica {
  desde: string;
  hasta: string;
  agrupar: AgruparAnalitica;
  resumen: { actual: MesAnalitica; anterior: MesAnalitica };
  meses: MesAnalitica[];
  grupos: GrupoAnalitica[];
  mapa: CeldaAnalitica[];
  personas: PersonaAnalitica[];
}

export interface FiltroAnalitica {
  periodo: PeriodoAnalitica;
  agrupar: AgruparAnalitica;
  sucursalId: number;
  areaId: number;
  razonSocialId: number;
}
