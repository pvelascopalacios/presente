/** Avisos por correo de los usuarios del panel (GET/PUT /api/avisos/mios). */
export type DiasResumen = 'LUN_VIE' | 'LUN_SAB' | 'TODOS';
export type TipoAviso = 'RESUMEN_DIA' | 'EXTRA' | 'SOLICITUDES' | 'SEMANAL' | 'EQUIPOS' | 'TODOS';

export interface OpcionAviso {
  /** Si sus permisos le dejan recibirlo. */
  disponible: boolean;
  activo: boolean;
}

export interface MisAvisos {
  correo: string;
  /** "toda la empresa", "Centro y Norte" o "las áreas que diriges". */
  alcance: string;
  resumenDia: OpcionAviso;
  resumenHora: number;
  resumenDias: DiasResumen;
  extra: OpcionAviso;
  solicitudes: OpcionAviso;
  semanal: OpcionAviso;
  /** "La Espiga · Presente <avisos@presentechecador.com>" */
  remitente: string;
  /** Tablets y celulares de cuadrilla que dejan de reportar en horario de turnos. Servidores anteriores no lo mandan. */
  equipos?: OpcionAviso;
  /** Tras cuántos minutos sin reportar se avisa: 15, 30, 60 o 120. */
  equiposMinutos?: number;
}

export interface MisAvisosRequest {
  resumenDia: boolean;
  resumenHora: number;
  resumenDias: DiasResumen;
  extra: boolean;
  solicitudes: boolean;
  semanal: boolean;
  equipos?: boolean;
  equiposMinutos?: number;
}

export interface CorreoEmpresa {
  remitenteNombre: string | null;
  responderA: string | null;
  nombrePorDefecto: string;
  direccion: string;
}

export interface BajaAviso {
  empresa: string;
  correo: string;
  tipo: TipoAviso;
  confirmada: boolean;
}
