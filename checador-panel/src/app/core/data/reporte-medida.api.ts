import { inject, Injectable } from '@angular/core';
import { ApiHttpService } from '../api/api-http.service';
import { ApiResponse } from '../api/api.models';

export type NivelReporte = 'DIA' | 'EMPLEADO';

export interface ColumnaReporte {
  id: string;
  titulo: string;
  grupo: string;
  /** DIA, EMPLEADO o AMBOS. */
  nivel: 'DIA' | 'EMPLEADO' | 'AMBOS';
  /** Encabezado sugerido para el CSV. */
  encabezado: string;
}

export interface ColumnaElegida {
  id: string;
  encabezado: string;
}

export interface ConfigReporte {
  nivel: NivelReporte;
  columnas: ColumnaElegida[];
  formatoHoras: 'DECIMAL' | 'HHMM';
  separador: 'COMA' | 'PUNTO_Y_COMA';
}

export interface VistaPrevia {
  encabezados: string[];
  filas: string[][];
  total: number;
}

export interface PlantillaReporte {
  plantillaId: number;
  nombre: string;
  config: ConfigReporte;
}

/** "Reporte a tu medida": columnas, vista previa, CSV y plantillas de la empresa. */
/** Solo la gente de una razón social o de un registro patronal. */
export interface FiltroPatron {
  razonSocialId?: number;
  registroPatronalId?: number;
}

@Injectable({ providedIn: 'root' })
export class ReporteMedidaApi {
  private readonly api = inject(ApiHttpService);

  columnas(): Promise<ColumnaReporte[]> {
    return this.api.get('/api/reportes/medida/columnas');
  }

  vistaPrevia(config: ConfigReporte, desde: string, hasta: string, sucursalId: number | null, patron: FiltroPatron = {}): Promise<VistaPrevia> {
    return this.api.post('/api/reportes/medida/vista-previa', { config, desde, hasta, sucursalId, ...patron });
  }

  descargar(config: ConfigReporte, desde: string, hasta: string, sucursalId: number | null, patron: FiltroPatron = {}): Promise<void> {
    return this.api.descargarPost('/api/reportes/medida/csv', { config, desde, hasta, sucursalId, ...patron }, 'reporte.csv');
  }

  plantillas(): Promise<PlantillaReporte[]> {
    return this.api.get('/api/reportes/medida/plantillas');
  }

  crearPlantilla(nombre: string, config: ConfigReporte): Promise<ApiResponse<PlantillaReporte>> {
    return this.api.postRaw('/api/reportes/medida/plantillas', { nombre, config });
  }

  actualizarPlantilla(id: number, nombre: string, config: ConfigReporte): Promise<ApiResponse<PlantillaReporte>> {
    return this.api.putRaw(`/api/reportes/medida/plantillas/${id}`, { nombre, config });
  }

  borrarPlantilla(id: number): Promise<ApiResponse<void>> {
    return this.api.deleteRaw(`/api/reportes/medida/plantillas/${id}`);
  }
}
