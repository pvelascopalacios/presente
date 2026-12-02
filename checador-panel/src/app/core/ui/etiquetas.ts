import { TipoAlerta } from '../models/panel.models';

/** Textos y clases de estado compartidos por varias pantallas. */

export const TITULO_ALERTA: Record<TipoAlerta, string> = {
  EXTRA_CERCA_LIMITE: 'Cerca del tope de extra',
  EXTRA_SEMANAL_EXCEDIDA: 'Tope de extra rebasado',
  EXTRA_FUERA_DE_LEY: 'Extra fuera de ley',
  DIAS_EXTRA_EXCEDIDOS: 'Más de 4 días con extra',
  EXTRA_DIARIA_EXCEDIDA: 'Más de 4 h extra en un día',
  JORNADA_DIARIA_EXCEDIDA: 'Más de 12 h en un día',
  SIN_SALIDA: 'Sin salida',
};

/** Las graves en rojo; las de seguimiento en ámbar. */
export function claseAlerta(tipo: TipoAlerta): 'error' | 'aviso' {
  return tipo === 'EXTRA_CERCA_LIMITE' || tipo === 'SIN_SALIDA' ? 'aviso' : 'error';
}

const FECHA_CORTA = new Intl.DateTimeFormat('es-MX', { weekday: 'short', day: 'numeric', month: 'short' });

/** Alertas semanales: "semana del 16 nov"; diarias: "mié 18 nov". */
export function cuandoAlerta(fechaReferencia: string, semanal: boolean): string {
  const [a, m, d] = fechaReferencia.split('-').map(Number);
  const fecha = new Date(a, m - 1, d);
  if (semanal) {
    const fin = new Date(a, m - 1, d + 6);
    return `semana ${d}–${fin.getDate()} ${fin.toLocaleDateString('es-MX', { month: 'short' })}`;
  }
  return FECHA_CORTA.format(fecha);
}
