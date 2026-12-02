/** Formatos de la consola (dinero y fechas sin hora). */

const PESOS = new Intl.NumberFormat('es-MX', { style: 'currency', currency: 'MXN', maximumFractionDigits: 0 });
const PESOS_CENTAVOS = new Intl.NumberFormat('es-MX', { style: 'currency', currency: 'MXN' });
const FECHA = new Intl.DateTimeFormat('es-MX', { day: '2-digit', month: '2-digit', year: 'numeric' });

export function pesos(n: number | null | undefined): string {
  return PESOS.format(n ?? 0);
}

export function pesosCentavos(n: number | null | undefined): string {
  return PESOS_CENTAVOS.format(n ?? 0);
}

/** "2026-12-03" → "03/12/2026" (sin pasar por UTC). */
export function fecha(iso: string | null | undefined): string {
  if (!iso) {
    return '—';
  }
  const [a, m, d] = iso.slice(0, 10).split('-').map(Number);
  return FECHA.format(new Date(a, m - 1, d));
}

export function fechaHora(iso: string | null | undefined): string {
  if (!iso) {
    return 'Nunca';
  }
  return new Intl.DateTimeFormat('es-MX', { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit' })
    .format(new Date(iso));
}

/** Fecha ISO local de hoy más n días. */
export function hoyMas(dias = 0): string {
  const d = new Date();
  d.setDate(d.getDate() + dias);
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const dia = String(d.getDate()).padStart(2, '0');
  return `${d.getFullYear()}-${m}-${dia}`;
}

/** Día 1 del mes siguiente (ISO local). */
export function primeroDelMesSiguiente(): string {
  const d = new Date();
  const s = new Date(d.getFullYear(), d.getMonth() + 1, 1);
  return `${s.getFullYear()}-${String(s.getMonth() + 1).padStart(2, '0')}-01`;
}

/** "hace 5 min", "hace 3 h", "hace 2 días". */
export function haceCuanto(iso: string | null | undefined): string {
  if (!iso) {
    return 'nunca';
  }
  const min = Math.round((Date.now() - new Date(iso).getTime()) / 60000);
  if (min < 1) {
    return 'hace un momento';
  }
  if (min < 60) {
    return `hace ${min} min`;
  }
  const h = Math.round(min / 60);
  if (h < 48) {
    return `hace ${h} h`;
  }
  return `hace ${Math.round(h / 24)} días`;
}
