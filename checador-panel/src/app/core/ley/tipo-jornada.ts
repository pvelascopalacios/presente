/**
 * Tipo de jornada según el horario (art. 60 LFT) y su máximo diario (art. 61).
 * Mismo cálculo que el servidor (TipoJornada.java), para la vista previa del formulario.
 */
export type TipoJornada = 'DIURNA' | 'NOCTURNA' | 'MIXTA';

export const TIPOS_JORNADA: Record<TipoJornada, { etiqueta: string; maxMinutos: number; icono: string }> = {
  DIURNA: { etiqueta: 'Diurna', maxMinutos: 480, icono: '☀' },
  NOCTURNA: { etiqueta: 'Nocturna', maxMinutos: 420, icono: '☾' },
  MIXTA: { etiqueta: 'Mixta', maxMinutos: 450, icono: '◐' },
};

/** Desde 3 h 30 min nocturnas, una mixta se reputa nocturna. */
const MIXTA_MAX_NOCTURNOS = 210;

export function tipoJornada(entradaMin: number, salidaMin: number): TipoJornada {
  let dur = salidaMin - entradaMin;
  if (dur <= 0) {
    dur += 24 * 60;
  }
  let nocturnos = 0;
  for (let m = 0; m < dur; m++) {
    const t = (entradaMin + m) % (24 * 60);
    if (t >= 20 * 60 || t < 6 * 60) {
      nocturnos++;
    }
  }
  if (nocturnos === 0) {
    return 'DIURNA';
  }
  if (nocturnos === dur) {
    return 'NOCTURNA';
  }
  return nocturnos < MIXTA_MAX_NOCTURNOS ? 'MIXTA' : 'NOCTURNA';
}
