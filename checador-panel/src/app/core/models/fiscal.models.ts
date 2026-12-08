/** Razones sociales y registros patronales (1:1 con FiscalDtos del backend). */
export interface RegistroPatronal {
  registroPatronalId: number;
  razonSocialId: number;
  clave: string;
  descripcion: string | null;
  activo: boolean;
  /** Sucursales que lo tienen por defecto. */
  sucursales: string[];
  personas: number;
}

export interface RazonSocial {
  razonSocialId: number;
  nombre: string;
  rfc: string | null;
  principal: boolean;
  activo: boolean;
  personas: number;
  registros: RegistroPatronal[];
}

/** NSS: 11 dígitos; el último es verificador (mismo cálculo que el backend). */
export function nssValido(v: string): boolean {
  if (!/^\d{11}$/.test(v)) {
    return false;
  }
  let s = 0;
  for (let i = 0; i < 10; i++) {
    const d = Number(v[i]) * (i % 2 ? 2 : 1);
    s += d > 9 ? d - 9 : d;
  }
  return (10 - (s % 10)) % 10 === Number(v[10]);
}

export const CURP_RE = /^[A-Z][AEIOUX][A-Z]{2}\d{6}[HMX][A-Z]{5}[A-Z0-9]\d$/;
export const RFC_PERSONA_RE = /^[A-ZÑ&]{4}\d{6}[A-Z0-9]{3}$/;
export const RFC_PATRON_RE = /^[A-ZÑ&]{3,4}\d{6}[A-Z0-9]{3}$/;
export const REGISTRO_RE = /^[A-Z]\d{10}$/;
