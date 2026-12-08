import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { UbicacionChecada } from '../../core/models/panel.models';

export type GravedadUbicacion = 'GRAVE' | 'AVISO';

/** Motivos de revisión que tienen que ver con la ubicación (los pone el servidor al registrar). */
export function alertasUbicacion(motivoRevision: string | null | undefined): { texto: string; gravedad: GravedadUbicacion }[] {
  if (!motivoRevision) {
    return [];
  }
  return motivoRevision
    .split(';')
    .map((m) => m.trim())
    .filter((m) => m.startsWith('Ubicación falsa') || m.startsWith('Salto imposible') || m.startsWith('Ubicación vieja'))
    .map((m) => ({ texto: m, gravedad: m.startsWith('Ubicación vieja') ? 'AVISO' : 'GRAVE' }));
}

/** "350 m" o "1.2 km". */
export function metrosTexto(m: number | null | undefined): string {
  if (m == null) {
    return '';
  }
  return m < 1000 ? `${Math.round(m)} m` : `${(m / 1000).toFixed(m < 10000 ? 1 : 0)} km`;
}

/** La más grave de las alertas de ubicación de una checada, o null si no tiene. */
export function gravedadUbicacion(motivoRevision: string | null | undefined): GravedadUbicacion | null {
  const a = alertasUbicacion(motivoRevision);
  return a.length === 0 ? null : a.some((x) => x.gravedad === 'GRAVE') ? 'GRAVE' : 'AVISO';
}

/**
 * Dónde se hizo una checada desde celular: alertas de ubicación sospechosa, mapa y, si la hay,
 * la checada anterior para ver el salto.
 */
@Component({
  selector: 'app-ubicacion-checada',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (alertas().length) {
      <div class="alertas" role="note" aria-label="Ubicación sospechosa">
        @for (a of alertas(); track a.texto) {
          <span class="alerta" [class.alerta--aviso]="a.gravedad === 'AVISO'">{{ a.texto }}</span>
        }
      </div>
    }
    @switch (ubicacion().zona) {
      @case ('FUERA') {
        <div class="zona zona--fuera">
          Fuera de la zona de la sucursal: a {{ metros(ubicacion().distanciaM) }} (zona de {{ ubicacion().zonaRadioM }} m)
        </div>
      }
      @case ('IMPRECISA') {
        <div class="zona zona--imprecisa">
          GPS impreciso: no se pudo validar la zona (a {{ metros(ubicacion().distanciaM) }}, zona de {{ ubicacion().zonaRadioM }} m)
        </div>
      }
      @case ('DENTRO') {
        <div class="zona zona--dentro">Dentro de la zona de la sucursal (a {{ metros(ubicacion().distanciaM) }})</div>
      }
    }
    <div class="mapa">
      <iframe [src]="mapaEmbed()" title="Mapa de la checada" loading="lazy" referrerpolicy="no-referrer"></iframe>
    </div>
    <div class="pie">
      <div class="lugares">
        @if (ubicacion().anterior; as a) {
          <div class="lugar lugar--antes">
            <span class="punto punto--antes" aria-hidden="true"></span>
            <span><b>Antes</b> · {{ a.direccion ?? coords(a.latitud, a.longitud) }} · {{ cuando(a.tsChecada) }}</span>
          </div>
        }
        <div class="lugar">
          <span class="punto" aria-hidden="true"></span>
          <span>
            <b>{{ ubicacion().anterior ? 'Esta checada' : 'Ubicación' }}</b> · {{ ubicacion().direccion ?? coords(ubicacion().latitud, ubicacion().longitud) }}
            @if (ubicacion().precisionM != null) {
              · ±{{ redondo(ubicacion().precisionM!) }} m
            }
          </span>
        </div>
        @if (ubicacion().anterior; as a) {
          <div class="distancia">{{ distanciaTexto() }} desde la checada anterior</div>
        }
      </div>
      <a class="ver" [href]="mapaExterno()" target="_blank" rel="noopener">
        {{ ubicacion().anterior ? 'Ver ruta en mapa' : 'Ver en mapa' }}
      </a>
    </div>
  `,
  styles: `
    :host { display: flex; flex-direction: column; gap: 10px; }
    .alertas { display: flex; flex-wrap: wrap; gap: 6px; }
    .alerta {
      padding: 4px 10px; border-radius: 999px; font-size: 12px; font-weight: 600;
      background: var(--c-error-fondo); color: var(--c-error-texto);
    }
    .alerta--aviso { background: var(--c-aviso-fondo); color: var(--c-aviso-texto); }
    .zona { font-size: 13px; font-weight: 600; padding: 6px 10px; border-radius: 8px; }
    .zona--fuera { background: var(--c-aviso-fondo); color: var(--c-aviso-texto); }
    .zona--imprecisa { background: var(--c-neutro-fondo); color: var(--c-texto-2); }
    .zona--dentro { background: var(--c-ok-fondo); color: var(--c-ok-texto); }
    .mapa { border-radius: 12px; overflow: hidden; border: 1px solid var(--c-borde); height: 190px; background: var(--c-superficie-2); }
    iframe { width: 100%; height: 100%; border: 0; display: block; }
    .pie { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: flex-start; gap: 8px; }
    .lugares { display: flex; flex-direction: column; gap: 4px; font-size: 13px; color: var(--c-texto-2); min-width: 0; flex: 1 1 240px; }
    .lugar { display: flex; align-items: baseline; gap: 8px; }
    .punto { flex: none; width: 9px; height: 9px; border-radius: 50%; background: #2563eb; transform: translateY(-1px); }
    .punto--antes { background: #94a3b8; }
    .distancia { font-size: 12px; color: var(--c-texto-suave); padding-left: 17px; }
    .ver { font-size: 13px; font-weight: 600; white-space: nowrap; }
  `,
})
export class UbicacionChecadaVista {
  private readonly sanitizer = inject(DomSanitizer);

  readonly ubicacion = input.required<UbicacionChecada>();
  readonly motivoRevision = input<string | null>(null);

  protected readonly alertas = computed(() => {
    const a = alertasUbicacion(this.motivoRevision());
    // Si el celular avisó de app falsa pero no hay motivo (checada vieja), igual se muestra.
    if (this.ubicacion().simulada && !a.some((x) => x.texto.startsWith('Ubicación falsa'))) {
      a.unshift({ texto: 'Ubicación falsa: app que inventa la ubicación', gravedad: 'GRAVE' });
    }
    return a;
  });

  /** Mapa de OpenStreetMap con la checada marcada y, si hay anterior, encuadrando las dos. */
  protected readonly mapaEmbed = computed<SafeResourceUrl>(() => {
    const u = this.ubicacion();
    const pts = [[u.latitud, u.longitud]];
    if (u.anterior) {
      pts.push([u.anterior.latitud, u.anterior.longitud]);
    }
    const lats = pts.map((p) => p[0]);
    const lons = pts.map((p) => p[1]);
    const margenLat = Math.max((Math.max(...lats) - Math.min(...lats)) * 0.25, 0.004);
    const margenLon = Math.max((Math.max(...lons) - Math.min(...lons)) * 0.25, 0.006);
    const bbox = [
      Math.min(...lons) - margenLon,
      Math.min(...lats) - margenLat,
      Math.max(...lons) + margenLon,
      Math.max(...lats) + margenLat,
    ].map((n) => n.toFixed(5));
    const url =
      `https://www.openstreetmap.org/export/embed.html?bbox=${bbox.join('%2C')}` +
      `&layer=mapnik&marker=${u.latitud.toFixed(5)}%2C${u.longitud.toFixed(5)}`;
    return this.sanitizer.bypassSecurityTrustResourceUrl(url);
  });

  protected readonly mapaExterno = computed(() => {
    const u = this.ubicacion();
    return u.anterior
      ? `https://www.google.com/maps/dir/?api=1&origin=${u.anterior.latitud},${u.anterior.longitud}&destination=${u.latitud},${u.longitud}`
      : `https://www.google.com/maps/search/?api=1&query=${u.latitud},${u.longitud}`;
  });

  protected readonly distanciaTexto = computed(() => {
    const u = this.ubicacion();
    if (!u.anterior) {
      return '';
    }
    const km = distanciaKm(u.anterior.latitud, u.anterior.longitud, u.latitud, u.longitud);
    return km < 1 ? `${Math.round(km * 1000)} m` : `${km < 10 ? km.toFixed(1) : Math.round(km)} km`;
  });

  protected coords(lat: number, lon: number): string {
    return `${lat.toFixed(5)}, ${lon.toFixed(5)}`;
  }

  protected cuando(iso: string): string {
    return new Date(iso).toLocaleString('es-MX', { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit' });
  }

  protected metros(m: number | null | undefined): string {
    return metrosTexto(m);
  }

  protected redondo(n: number): number {
    return Math.round(n);
  }
}

function distanciaKm(lat1: number, lon1: number, lat2: number, lon2: number): number {
  const r = 6371;
  const rad = (g: number) => (g * Math.PI) / 180;
  const dLat = rad(lat2 - lat1);
  const dLon = rad(lon2 - lon1);
  const h = Math.sin(dLat / 2) ** 2 + Math.cos(rad(lat1)) * Math.cos(rad(lat2)) * Math.sin(dLon / 2) ** 2;
  return 2 * r * Math.asin(Math.min(1, Math.sqrt(h)));
}
