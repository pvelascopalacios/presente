import { PortalDia, PortalSolicitud } from '../../core/portal/portal.models';

export type Tono = 'ok' | 'aviso' | 'error' | 'lila' | 'neutro';

/** 8.1 h; 0 → "0 h". */
export function horas(minutos: number): string {
  if (!minutos) {
    return '0 h';
  }
  const h = minutos / 60;
  return `${Number.isInteger(h) ? h : h.toFixed(1)} h`;
}

/** "lun 30", "mar 1" a partir de 2026-11-30. */
export function diaCorto(iso: string): string {
  const d = fecha(iso);
  const dia = d.toLocaleDateString('es-MX', { weekday: 'short' }).replace('.', '');
  return `${dia.charAt(0).toUpperCase()}${dia.slice(1)} ${d.getDate()}`;
}

/** "21 de diciembre"; con año si no es el actual. */
export function fechaLarga(iso: string): string {
  const d = fecha(iso);
  const conAnio = d.getFullYear() !== new Date().getFullYear();
  return d.toLocaleDateString('es-MX', { day: 'numeric', month: 'long', ...(conAnio ? { year: 'numeric' } : {}) });
}

/** "21 al 23 de diciembre", "3 y 4 de diciembre", "12 de noviembre". */
export function rango(desde: string, hasta: string): string {
  if (desde === hasta) {
    return fechaLarga(desde);
  }
  const a = fecha(desde);
  const b = fecha(hasta);
  if (a.getMonth() === b.getMonth() && a.getFullYear() === b.getFullYear()) {
    const unidos = (b.getDate() - a.getDate() === 1) ? ' y ' : ' al ';
    return `${a.getDate()}${unidos}${fechaLarga(hasta)}`;
  }
  return `${fechaLarga(desde)} al ${fechaLarga(hasta)}`;
}

export function fecha(iso: string): Date {
  const [y, m, d] = iso.slice(0, 10).split('-').map(Number);
  return new Date(y, m - 1, d);
}

export function hoyIso(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

export function sumarDias(iso: string, n: number): string {
  const d = fecha(iso);
  d.setDate(d.getDate() + n);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

export function lunesDe(iso: string): string {
  const d = fecha(iso);
  const dia = (d.getDay() + 6) % 7;
  return sumarDias(iso, -dia);
}

/** Etiqueta y color de un día para el empleado. */
export function etiquetaDia(d: PortalDia, esHoy: boolean): { texto: string; tono: Tono } {
  if (d.estado === 'INCIDENCIA') {
    return { texto: d.incidencia ?? 'Incidencia', tono: 'lila' };
  }
  if (d.estado === 'FALTA') {
    return { texto: 'Falta', tono: 'error' };
  }
  if (d.estado === 'DESCANSO') {
    return { texto: 'Descanso', tono: 'neutro' };
  }
  if (d.estado === 'FESTIVO') {
    return { texto: 'Festivo', tono: 'neutro' };
  }
  if (d.estado === 'SIN_SALIDA') {
    return { texto: 'Sin salida', tono: 'aviso' };
  }
  if (d.estado === 'EN_CURSO' || (esHoy && !d.salida)) {
    return { texto: d.minutosRetardo > 0 ? `Retardo ${d.minutosRetardo} min` : 'En curso', tono: d.minutosRetardo > 0 ? 'aviso' : 'neutro' };
  }
  if (d.estado === 'PENDIENTE') {
    return { texto: 'Pendiente', tono: 'neutro' };
  }
  if (d.estado === 'SIN_TURNO') {
    return { texto: 'Sin turno', tono: 'neutro' };
  }
  if (d.minutosRetardo > 0) {
    return { texto: `Retardo ${d.minutosRetardo} min`, tono: 'aviso' };
  }
  return { texto: horas(d.minutosTrabajados), tono: 'ok' };
}

export function etiquetaSolicitud(s: PortalSolicitud): { texto: string; tono: Tono } {
  switch (s.estado) {
    case 'EN_REVISION':
      return { texto: 'En revisión', tono: 'lila' };
    case 'APROBADA':
      return { texto: 'Aprobada', tono: 'ok' };
    case 'RECHAZADA':
      return { texto: 'Rechazada', tono: 'error' };
    case 'CANCELADA':
      return { texto: 'Cancelada', tono: 'neutro' };
    case 'RESPONDIDA':
      return { texto: 'Respondida', tono: 'neutro' };
    default:
      return { texto: s.estado, tono: 'neutro' };
  }
}
