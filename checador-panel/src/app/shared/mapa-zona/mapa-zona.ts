import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

/** Tamaño del lienzo (se escala al ancho disponible). */
const ANCHO = 400;
const ALTO = 200;
const TESELA = 256;
/** El radio se dibuja de unos 55 px: se ve el círculo y un poco de calle alrededor. */
const RADIO_PX = 55;

interface Tesela {
  url: string;
  x: number;
  y: number;
}

/** Píxel del mundo (proyección web Mercator) a cierto zoom. */
function proyectar(lat: number, lon: number, z: number): { x: number; y: number } {
  const n = TESELA * 2 ** z;
  const rad = (lat * Math.PI) / 180;
  return {
    x: ((lon + 180) / 360) * n,
    y: ((1 - Math.log(Math.tan(rad) + 1 / Math.cos(rad)) / Math.PI) / 2) * n,
  };
}

/**
 * Mapa de OpenStreetMap con la zona de checado: el punto de la sucursal y el círculo del radio.
 * Opcionalmente, otro punto (una checada) para ver si cayó dentro o fuera.
 * Se arma con teselas en un SVG para que el círculo quede a escala real.
 */
@Component({
  selector: 'app-mapa-zona',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <svg [attr.viewBox]="'0 0 ' + ANCHO + ' ' + ALTO" role="img" [attr.aria-label]="descripcion()">
      @for (t of mapa().teselas; track t.url) {
        <image [attr.href]="t.url" [attr.x]="t.x" [attr.y]="t.y" [attr.width]="TESELA" [attr.height]="TESELA" />
      }
      <circle class="zona" [attr.cx]="ANCHO / 2" [attr.cy]="ALTO / 2" [attr.r]="mapa().radioPx" />
      <circle class="centro" [attr.cx]="ANCHO / 2" [attr.cy]="ALTO / 2" r="5" />
      @if (mapa().punto; as p) {
        <circle class="punto" [class.punto--fuera]="p.fuera" [attr.cx]="p.x" [attr.cy]="p.y" r="5" />
      }
    </svg>
    <span class="creditos">© OpenStreetMap</span>
  `,
  styles: `
    :host {
      position: relative;
      display: block;
      overflow: hidden;
      border: 1px solid var(--c-borde);
      border-radius: var(--r-control);
      background: var(--c-neutro-fondo);
      aspect-ratio: 2 / 1;
    }
    svg {
      display: block;
      width: 100%;
      height: 100%;
    }
    .zona {
      fill: var(--c-info);
      fill-opacity: 0.16;
      stroke: var(--c-info);
      stroke-width: 2;
      stroke-dasharray: 6 4;
    }
    .centro {
      fill: var(--c-info);
      stroke: #fff;
      stroke-width: 2;
    }
    .punto {
      fill: var(--c-ok);
      stroke: #fff;
      stroke-width: 2;
    }
    .punto--fuera {
      fill: var(--c-error);
    }
    .creditos {
      position: absolute;
      right: 4px;
      bottom: 2px;
      padding: 0 4px;
      border-radius: 3px;
      background: rgb(255 255 255 / 80%);
      color: #333;
      font-size: 10px;
    }
  `,
})
export class MapaZona {
  readonly latitud = input.required<number>();
  readonly longitud = input.required<number>();
  readonly radioM = input.required<number>();
  /** Otro punto a mostrar (por ejemplo, dónde checaron). */
  readonly puntoLatitud = input<number | null>(null);
  readonly puntoLongitud = input<number | null>(null);

  protected readonly ANCHO = ANCHO;
  protected readonly ALTO = ALTO;
  protected readonly TESELA = TESELA;

  protected readonly mapa = computed(() => {
    const lat = this.latitud();
    const lon = this.longitud();
    const radio = Math.max(this.radioM(), 10);
    // Metros por píxel a zoom 0 en esta latitud; se elige el zoom que deja el radio cerca de RADIO_PX.
    const mppZ0 = 156543.03392 * Math.cos((lat * Math.PI) / 180);
    const z = Math.min(18, Math.max(3, Math.floor(Math.log2((mppZ0 * RADIO_PX) / radio))));
    const c = proyectar(lat, lon, z);
    const izq = c.x - ANCHO / 2;
    const arr = c.y - ALTO / 2;
    const max = 2 ** z;
    const teselas: Tesela[] = [];
    for (let tx = Math.floor(izq / TESELA); tx <= Math.floor((izq + ANCHO) / TESELA); tx++) {
      for (let ty = Math.floor(arr / TESELA); ty <= Math.floor((arr + ALTO) / TESELA); ty++) {
        if (ty < 0 || ty >= max) {
          continue;
        }
        const x = ((tx % max) + max) % max;
        teselas.push({ url: `https://tile.openstreetmap.org/${z}/${x}/${ty}.png`, x: tx * TESELA - izq, y: ty * TESELA - arr });
      }
    }
    const radioPx = radio / (mppZ0 / 2 ** z);
    let punto: { x: number; y: number; fuera: boolean } | null = null;
    const pl = this.puntoLatitud();
    const pn = this.puntoLongitud();
    if (pl != null && pn != null) {
      const p = proyectar(pl, pn, z);
      const x = Math.min(ANCHO - 6, Math.max(6, p.x - izq));
      const y = Math.min(ALTO - 6, Math.max(6, p.y - arr));
      punto = { x, y, fuera: Math.hypot(p.x - c.x, p.y - c.y) > radioPx };
    }
    return { teselas, radioPx, punto };
  });

  protected readonly descripcion = computed(
    () => `Mapa de la zona de checado: círculo de ${Math.round(this.radioM())} metros alrededor de la sucursal`,
  );
}
