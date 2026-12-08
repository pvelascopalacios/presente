import { inject, Injectable } from '@angular/core';
import { ApiHttpService } from '../api/api-http.service';
import { Analitica, FiltroAnalitica } from '../models/analitica.models';

@Injectable({ providedIn: 'root' })
export class AnaliticaApi {
  private readonly api = inject(ApiHttpService);

  ver(f: FiltroAnalitica): Promise<Analitica> {
    const p: Record<string, string | number> = { periodo: f.periodo, agrupar: f.agrupar };
    if (f.sucursalId) {
      p['sucursalId'] = f.sucursalId;
    }
    if (f.areaId) {
      p['areaId'] = f.areaId;
    }
    if (f.razonSocialId) {
      p['razonSocialId'] = f.razonSocialId;
    }
    return this.api.get('/api/analitica', p);
  }
}
