import { inject, Injectable } from '@angular/core';
import { ApiHttpService } from '../api/api-http.service';
import { BajaAviso, CorreoEmpresa, MisAvisos, MisAvisosRequest, TipoAviso } from '../models/avisos.models';

@Injectable({ providedIn: 'root' })
export class AvisosApi {
  private readonly api = inject(ApiHttpService);

  mios(): Promise<MisAvisos> {
    return this.api.get('/api/avisos/mios');
  }

  guardar(r: MisAvisosRequest): Promise<MisAvisos> {
    return this.api.put('/api/avisos/mios', r);
  }

  /** Devuelve el mensaje del servidor ("Te mandamos un correo de prueba a …"). */
  async prueba(): Promise<string> {
    const r = await this.api.postRaw<void>('/api/avisos/prueba');
    return r.messages?.[0] ?? 'Te mandamos un correo de prueba.';
  }

  empresa(): Promise<CorreoEmpresa> {
    return this.api.get('/api/avisos/empresa');
  }

  guardarEmpresa(remitenteNombre: string | null, responderA: string | null): Promise<CorreoEmpresa> {
    return this.api.put('/api/avisos/empresa', { remitenteNombre, responderA });
  }

  verBaja(t: string, tipo: TipoAviso): Promise<BajaAviso> {
    return this.api.get('/api/publico/avisos/baja', { t, tipo });
  }

  confirmarBaja(t: string, tipo: TipoAviso): Promise<BajaAviso> {
    return this.api.post('/api/publico/avisos/baja', {}, { t, tipo });
  }
}
