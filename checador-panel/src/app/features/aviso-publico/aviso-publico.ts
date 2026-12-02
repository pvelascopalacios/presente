import { HttpBackend, HttpClient } from '@angular/common/http';
import { Component, inject, OnInit, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { environment } from '../../../environments/environment';
import { ApiResponse } from '../../core/api/api.models';
import { claveDesdeHost } from '../../core/empresa/empresa-actual.service';
import { AvisoPublico } from '../../core/models/privacidad.models';

const FECHA = new Intl.DateTimeFormat('es-MX', { day: '2-digit', month: 'long', year: 'numeric' });

/** Página pública del aviso de privacidad vigente: <clave>.<dominio>/aviso (en desarrollo, ?empresa=<clave>). */
@Component({
  selector: 'app-aviso-publico',
  template: `
    <main class="aviso-publico">
      @if (aviso(); as a) {
        <header>
          <div class="empresa">{{ a.empresa }}</div>
          <div class="meta">Versión {{ a.version }} · publicada el {{ fecha(a.publicadoEn) }}</div>
        </header>
        <article class="texto">{{ a.texto }}</article>
      } @else if (error()) {
        <p class="error">{{ error() }}</p>
      } @else {
        <p class="cargando">Cargando…</p>
      }
    </main>
  `,
  styles: `
    .aviso-publico { max-width: 760px; margin: 0 auto; padding: 32px 20px 64px; }
    header { margin-bottom: 20px; padding-bottom: 14px; border-bottom: 1px solid var(--c-borde); }
    .empresa { font-family: var(--f-titulo); font-size: 24px; font-weight: 700; }
    .meta { font-size: 13px; color: var(--c-texto-suave); margin-top: 4px; }
    .texto { white-space: pre-wrap; font-size: 15px; line-height: 1.65; }
    .error, .cargando { color: var(--c-texto-suave); }
  `,
})
export class AvisoPublicoPage implements OnInit {
  private readonly http = new HttpClient(inject(HttpBackend));

  protected readonly aviso = signal<AvisoPublico | null>(null);
  protected readonly error = signal<string | null>(null);

  async ngOnInit(): Promise<void> {
    const clave =
      claveDesdeHost(location.hostname, environment.dominioBase) ??
      (environment.production ? null : new URLSearchParams(location.search).get('empresa'));
    if (!clave) {
      this.error.set('Abre esta página desde la dirección de tu empresa.');
      return;
    }
    try {
      const r = await firstValueFrom(
        this.http.get<ApiResponse<AvisoPublico>>(`${environment.apiUrl}/api/publico/aviso`, { params: { clave } }),
      );
      this.aviso.set(r.data ?? null);
    } catch (e) {
      const err = e as { status?: number; error?: { messages?: string[] } };
      this.error.set(err.error?.messages?.[0] ?? 'No se pudo cargar el aviso de privacidad.');
    }
  }

  protected fecha(iso: string): string {
    return FECHA.format(new Date(iso));
  }
}
