import { Turno } from '../models/empleado.models';
import { TipoRol } from '../models/rol-rotativo.models';

/** Lo que le toca a un grupo un día (mismo cálculo que TurnoDelDiaService del backend). */
export interface CeldaRol {
  descanso: boolean;
  turno: Turno | null;
}

function fecha(iso: string): Date {
  const [y, m, d] = iso.slice(0, 10).split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d));
}

function dias(a: string, b: string): number {
  return Math.round((fecha(b).getTime() - fecha(a).getTime()) / 86400000);
}

function lunes(iso: string): string {
  const d = fecha(iso);
  const dow = (d.getUTCDay() + 6) % 7;
  d.setUTCDate(d.getUTCDate() - dow);
  return d.toISOString().slice(0, 10);
}

function modulo(a: number, n: number): number {
  return ((a % n) + n) % n;
}

/** Índice del paso del ciclo que toca en una fecha. */
export function indicePaso(tipo: TipoRol, nPasos: number, inicio: string, dia: string): number {
  const i = tipo === 'SEMANAS' ? Math.floor(dias(lunes(inicio), lunes(dia)) / 7) : dias(inicio, dia);
  return modulo(i, nPasos);
}

export function celdaRol(tipo: TipoRol, pasos: (number | null)[], turnos: Map<number, Turno>, inicio: string, dia: string): CeldaRol {
  if (pasos.length === 0) {
    return { descanso: true, turno: null };
  }
  const id = pasos[indicePaso(tipo, pasos.length, inicio, dia)];
  const t = id === null ? null : (turnos.get(id) ?? null);
  if (!t) {
    return { descanso: true, turno: null };
  }
  if (tipo === 'SEMANAS') {
    const iso = ((fecha(dia).getUTCDay() + 6) % 7) + 1;
    return { descanso: !t.diasLaborables.includes(iso), turno: t };
  }
  return { descanso: false, turno: t };
}

export function es24(t: Turno | null | undefined): boolean {
  return !!t && t.horaEntrada.slice(0, 5) === t.horaSalida.slice(0, 5);
}

export function horarioCorto(t: Turno): string {
  return es24(t) ? `24 h · ${t.horaEntrada.slice(0, 5)}` : `${t.horaEntrada.slice(0, 5)}–${t.horaSalida.slice(0, 5)}`;
}
