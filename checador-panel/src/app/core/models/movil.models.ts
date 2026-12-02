/** Checada móvil de un empleado (tarjeta de su ficha). */
export interface Movil {
  permitido: boolean;
  vinculado: boolean;
  /** Marca y modelo del celular, si la app lo informó. */
  equipo: string | null;
  vinculadoEn: string | null;
  ultimaConexion: string | null;
  versionApp: string | null;
  pendientesCola: number | null;
  /** Si hay un código vigente sin usar, cuándo vence. */
  codigoExpira: string | null;
  ultimaChecada: string | null;
}

export interface CodigoMovil {
  movil: Movil;
  codigoVinculacion: string;
  expira: string;
}
