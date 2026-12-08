import { ChangeDetectionStrategy, Component, computed, effect, inject, input, model, signal, untracked } from '@angular/core';
import { ConfigApi } from '../../../core/data/config.api';
import { ModoZona, ZonaChecado } from '../../../core/models/panel.models';
import { MapaZona } from '../../../shared/mapa-zona/mapa-zona';

export const ZONA_INICIAL: ZonaChecado = { latitud: null, longitud: null, radioM: 150, modo: 'APAGADA' };

/**
 * Lee coordenadas de lo que pegue RH: "16.279712, -97.819604" o un enlace de Google Maps
 * (con @lat,lng, ?q=lat,lng o !3dlat!4dlng). Null si no se reconoce.
 */
export function leerCoordenadas(texto: string): { latitud: number; longitud: number } | null {
  const t = texto.trim();
  if (!t) {
    return null;
  }
  const patrones = [
    /!3d(-?\d+(?:\.\d+)?)!4d(-?\d+(?:\.\d+)?)/,
    /@(-?\d+(?:\.\d+)?),\s*(-?\d+(?:\.\d+)?)/,
    /[?&](?:q|query|ll|center|destination)=(-?\d+(?:\.\d+)?)(?:,|%2C)\s*(-?\d+(?:\.\d+)?)/i,
    /^\s*\(?\s*(-?\d{1,2}(?:\.\d+)?)\s*[,\s]\s*(-?\d{1,3}(?:\.\d+)?)\s*\)?\s*$/,
  ];
  for (const p of patrones) {
    const m = t.match(p);
    if (m) {
      const latitud = Number(m[1]);
      const longitud = Number(m[2]);
      if (Math.abs(latitud) <= 90 && Math.abs(longitud) <= 180 && !(latitud === 0 && longitud === 0)) {
        return { latitud: Number(latitud.toFixed(6)), longitud: Number(longitud.toFixed(6)) };
      }
    }
  }
  return null;
}

function textoDe(z: ZonaChecado): string {
  return z.latitud == null || z.longitud == null ? '' : `${z.latitud.toFixed(6)}, ${z.longitud.toFixed(6)}`;
}

const MODOS: { id: ModoZona; titulo: string; texto: string }[] = [
  { id: 'APAGADA', titulo: 'Apagado', texto: 'No se revisa dónde checan.' },
  { id: 'MARCAR', titulo: 'Marcar para revisar', texto: 'La checada cuenta y aparece en «Por revisar».' },
  { id: 'BLOQUEAR', titulo: 'No dejar checar', texto: 'El celular pide acercarse a la sucursal.' },
];

/**
 * Zona de checado (geocerca) de una sucursal: punto, radio y qué hacer fuera.
 * Trabaja sobre el valor del padre ([(zona)]); `invalida` avisa si el texto de ubicación no se entiende.
 */
@Component({
  selector: 'app-zona-checado',
  imports: [MapaZona],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './zona-checado.html',
  styleUrl: './zona-checado.scss',
})
export class ZonaChecadoEditor {
  private readonly api = inject(ConfigApi);

  /** Null mientras la sucursal no existe (no hay checadas de dónde tomar el punto). */
  readonly sucursalId = input<number | null>(null);
  /** El padre lo cambia cada vez que abre el panel: el texto se vuelve a tomar del valor que llega. */
  readonly apertura = input(0);
  readonly zona = model.required<ZonaChecado>();
  /** True si lo escrito en la ubicación no se reconoce (el padre no debe guardar). */
  readonly invalida = model(false);

  protected readonly MODOS = MODOS;
  protected readonly texto = signal('');
  protected readonly error = signal<string | null>(null);
  protected readonly aviso = signal<string | null>(null);
  protected readonly buscando = signal<'GPS' | 'CHECADA' | null>(null);

  protected readonly conPunto = computed(() => this.zona().latitud != null && this.zona().longitud != null);
  protected readonly radioTexto = computed(() => {
    const r = this.zona().radioM;
    return r < 1000 ? `${r} m` : `${(r / 1000).toFixed(1)} km`;
  });

  constructor() {
    effect(() => {
      this.apertura();
      const z = this.zona();
      untracked(() => {
        if (this.aperturaVista !== this.apertura()) {
          this.aperturaVista = this.apertura();
          this.texto.set(textoDe(z));
          this.error.set(null);
          this.aviso.set(null);
          this.invalida.set(false);
        }
      });
    });
  }

  private aperturaVista = -1;

  protected escribir(valor: string): void {
    this.texto.set(valor);
    this.aviso.set(null);
    if (!valor.trim()) {
      this.error.set(null);
      this.invalida.set(false);
      this.zona.update((z) => ({ ...z, latitud: null, longitud: null, modo: 'APAGADA' }));
      return;
    }
    const c = leerCoordenadas(valor);
    if (!c) {
      this.error.set(
        valor.includes('goo.gl')
          ? 'Los enlaces cortos de Google Maps no traen las coordenadas. Ábrelo y copia el número que aparece al tocar el punto.'
          : 'Escribe latitud y longitud separadas por coma (16.279712, -97.819604) o pega un enlace de Google Maps.',
      );
      this.invalida.set(true);
      return;
    }
    this.error.set(null);
    this.invalida.set(false);
    this.zona.update((z) => ({ ...z, ...c }));
  }

  protected radio(valor: string): void {
    const r = Math.min(5000, Math.max(50, Math.round(Number(valor) / 10) * 10));
    this.zona.update((z) => ({ ...z, radioM: r }));
  }

  protected elegirModo(modo: ModoZona): void {
    if (modo !== 'APAGADA' && !this.conPunto()) {
      this.error.set('Primero indica dónde está la sucursal.');
      return;
    }
    this.zona.update((z) => ({ ...z, modo }));
  }

  /** Ubicación de esta computadora o celular (sirve si RH está en la sucursal). */
  protected usarDondeEstoy(): void {
    if (!('geolocation' in navigator)) {
      this.error.set('Este navegador no da la ubicación. Pega las coordenadas.');
      return;
    }
    this.buscando.set('GPS');
    navigator.geolocation.getCurrentPosition(
      (p) => {
        this.buscando.set(null);
        this.fijar(p.coords.latitude, p.coords.longitude);
        const precision = Math.round(p.coords.accuracy);
        this.aviso.set(
          precision > 100
            ? `Ubicación aproximada (±${precision} m). En una computadora suele ser poco precisa: revisa el punto en el mapa.`
            : `Ubicación tomada (±${precision} m).`,
        );
      },
      (e) => {
        this.buscando.set(null);
        this.error.set(
          e.code === e.PERMISSION_DENIED
            ? 'El navegador no dio permiso de ubicación. Actívalo en el candado de la barra de dirección o pega las coordenadas.'
            : 'No se pudo obtener la ubicación. Pega las coordenadas.',
        );
      },
      { enableHighAccuracy: true, timeout: 15000, maximumAge: 0 },
    );
  }

  /** El punto de la checada más reciente hecha desde celular en esta sucursal. */
  protected async tomarDeChecada(): Promise<void> {
    const id = this.sucursalId();
    if (!id) {
      return;
    }
    this.buscando.set('CHECADA');
    try {
      const u = await this.api.ultimaUbicacion(id);
      if (!u) {
        this.error.set('Todavía no hay checadas desde celular en esta sucursal.');
        return;
      }
      this.fijar(u.latitud, u.longitud);
      const cuando = new Date(u.tsChecada).toLocaleString('es-MX', { dateStyle: 'medium', timeStyle: 'short' });
      this.aviso.set(
        `Tomada de la checada de ${u.empleado}, ${cuando}` + (u.precisionM != null ? ` (±${Math.round(u.precisionM)} m).` : '.'),
      );
    } catch {
      this.error.set('No se pudo consultar la última checada.');
    } finally {
      this.buscando.set(null);
    }
  }

  private fijar(lat: number, lon: number): void {
    const latitud = Number(lat.toFixed(6));
    const longitud = Number(lon.toFixed(6));
    this.zona.update((z) => ({ ...z, latitud, longitud }));
    this.texto.set(`${latitud.toFixed(6)}, ${longitud.toFixed(6)}`);
    this.error.set(null);
    this.invalida.set(false);
  }

  protected leer(e: Event): string {
    return (e.target as HTMLInputElement).value;
  }
}
