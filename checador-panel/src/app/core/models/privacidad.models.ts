export interface AvisoPrivacidad {
  avisoPrivacidadId: number;
  version: number;
  responsable: string;
  domicilio: string;
  correoArco: string;
  encargado: string;
  texto: string;
  textoHash: string;
  publicadoEn: string;
  publicadoPor: string | null;
}

export interface Privacidad {
  vigente: AvisoPrivacidad | null;
  anteriores: AvisoPrivacidad[];
  /** https://<clave>.<dominio>/aviso (null si no hay dominio configurado). */
  ligaPublica: string | null;
  firmaron: number;
  empleados: number;
}

export interface AvisoRequest {
  responsable: string;
  domicilio: string;
  correoArco: string;
  encargado: string;
}

export type MedioRevocacion = 'ESCRITO' | 'CORREO' | 'VERBAL' | 'OTRO';

export interface Revocacion {
  revocacionId: number;
  fechaSolicitud: string;
  medio: MedioRevocacion;
  nota: string | null;
  registradoPor: string | null;
  registradoEn: string;
}

export interface Desacuerdo {
  correccionId: number;
  empleadoId: number;
  empleado: string;
  numeroEmpleado: string;
  descripcion: string;
  motivo: string;
  corrigio: string;
  respondidoEn: string;
  folio: string | null;
}

export interface AvisoPublico {
  empresa: string;
  version: number;
  texto: string;
  publicadoEn: string;
}
