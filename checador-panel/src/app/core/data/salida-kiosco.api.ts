import { inject, Injectable } from '@angular/core';
import { ApiHttpService } from '../api/api-http.service';
import { ApiResponse } from '../api/api.models';

/** PIN para sacar las tablets del modo kiosco (solo administradores de RH). */
export interface SalidaKiosco {
  configurado: boolean;
  actualizadoEn: string | null;
  /** Correo de quien lo configuró o lo quitó por última vez. */
  actualizadoPor: string | null;
}

@Injectable({ providedIn: 'root' })
export class SalidaKioscoApi {
  private readonly api = inject(ApiHttpService);

  estado(): Promise<SalidaKiosco> {
    return this.api.get('/api/dispositivos/salida-kiosco');
  }

  guardar(pin: string): Promise<ApiResponse<SalidaKiosco>> {
    return this.api.putRaw('/api/dispositivos/salida-kiosco', { pin });
  }

  quitar(): Promise<ApiResponse<SalidaKiosco>> {
    return this.api.deleteRaw('/api/dispositivos/salida-kiosco');
  }
}
