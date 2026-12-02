/** Utilidades de formato compartidas (fechas locales, horas, iniciales). */

/** Fecha local (no UTC) en formato ISO: 2026-11-19. */
export function hoyIso(): string {
  return fechaIso(new Date());
}

export function fechaIso(d: Date): string {
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const dia = String(d.getDate()).padStart(2, '0');
  return `${d.getFullYear()}-${m}-${dia}`;
}

/** 485 → "8:05". */
export function hm(minutos: number | null | undefined): string {
  const m = Math.max(0, Math.round(minutos ?? 0));
  return `${Math.floor(m / 60)}:${String(m % 60).padStart(2, '0')}`;
}

/** Minutos para leer de un vistazo: "45 min", "1 h", "3 h 20 min". */
export function duracion(minutos: number | null | undefined): string {
  const m = Math.max(0, Math.round(minutos ?? 0));
  if (m < 60) {
    return `${m} min`;
  }
  const h = Math.floor(m / 60);
  const r = m % 60;
  return r === 0 ? `${h} h` : `${h} h ${r} min`;
}

/** "María Fernanda López" → "ML". */
export function iniciales(nombre: string | null | undefined): string {
  const partes = (nombre ?? '').trim().split(/\s+/).filter(Boolean);
  if (partes.length === 0) {
    return '?';
  }
  const primera = partes[0][0] ?? '';
  const segunda = partes.length > 2 ? partes[partes.length - 2][0] : (partes[1]?.[0] ?? '');
  return (primera + segunda).toUpperCase();
}

const FECHA_LARGA = new Intl.DateTimeFormat('es-MX', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });

/** "2026-11-19" → "jueves, 19 de noviembre de 2026". */
export function fechaLarga(iso: string): string {
  const [a, m, d] = iso.split('-').map(Number);
  return FECHA_LARGA.format(new Date(a, m - 1, d));
}

/** Lunes de la semana de una fecha ISO. */
export function lunesDe(iso: string): string {
  const [a, m, d] = iso.split('-').map(Number);
  const f = new Date(a, m - 1, d);
  const dia = (f.getDay() + 6) % 7; // 0 = lunes
  f.setDate(f.getDate() - dia);
  return fechaIso(f);
}

/** Suma días a una fecha ISO. */
export function sumarDias(iso: string, dias: number): string {
  const [a, m, d] = iso.split('-').map(Number);
  return fechaIso(new Date(a, m - 1, d + dias));
}

const DIA_CORTO = new Intl.DateTimeFormat('es-MX', { weekday: 'short', day: 'numeric' });
const DIA_MES = new Intl.DateTimeFormat('es-MX', { day: 'numeric', month: 'short' });
const DIA_MES_ANIO = new Intl.DateTimeFormat('es-MX', { day: '2-digit', month: '2-digit', year: 'numeric' });

function aFecha(iso: string): Date {
  const [a, m, d] = iso.split('-').map(Number);
  return new Date(a, m - 1, d);
}

/** "2026-11-16" → "lun 16". */
export function diaCorto(iso: string): string {
  return DIA_CORTO.format(aFecha(iso));
}

/** "2026-11-16" → "16 nov". */
export function diaMes(iso: string): string {
  return DIA_MES.format(aFecha(iso));
}

/** "2026-11-16" → "16/11/2026". */
export function fechaNumerica(iso: string | null | undefined): string {
  return iso ? DIA_MES_ANIO.format(aFecha(iso)) : '—';
}

/** Periodo legible: "18 nov" o "18 – 20 nov". */
export function periodo(desde: string, hasta: string): string {
  return desde === hasta ? diaMes(desde) : `${diaMes(desde)} – ${diaMes(hasta)}`;
}

/** Antigüedad legible desde la fecha de ingreso: "3 años", "1 año 4 meses", "4 meses", "12 días". */
export function antiguedad(ingreso: string, hasta: Date = new Date()): string {
  const [a, m, d] = ingreso.split('-').map(Number);
  const ini = new Date(a, m - 1, d);
  let meses = (hasta.getFullYear() - ini.getFullYear()) * 12 + (hasta.getMonth() - ini.getMonth());
  if (hasta.getDate() < ini.getDate()) {
    meses--;
  }
  if (meses < 1) {
    const dias = Math.max(0, Math.round((hasta.getTime() - ini.getTime()) / 86_400_000));
    return dias === 1 ? '1 día' : `${dias} días`;
  }
  const anios = Math.floor(meses / 12);
  const resto = meses % 12;
  const tA = anios === 1 ? '1 año' : `${anios} años`;
  const tM = resto === 1 ? '1 mes' : `${resto} meses`;
  if (anios === 0) {
    return tM;
  }
  return resto === 0 || anios >= 3 ? tA : `${tA} ${tM}`;
}
