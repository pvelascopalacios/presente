import { Component, computed, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { mensajeDe } from '../../core/api/api-http.service';
import { UiApiError } from '../../core/api/api.models';
import { ConfigApi } from '../../core/data/config.api';
import { CodigoVinculacion } from '../../core/models/config.models';
import { Dispositivo, Sucursal } from '../../core/models/panel.models';
import { AvisoService } from '../../core/ui/aviso.service';
import { PanelLateral } from '../../shared/panel-lateral/panel-lateral';
import { ConsolaIcono } from '../consola/nucleo/consola-icono';
import { AuthService } from '../../core/auth/auth.service';
import { SalidaKioscoTarjeta } from './salida-kiosco/salida-kiosco';

type EstadoTablet = 'EN_LINEA' | 'SIN_CONEXION' | 'SIN_VINCULAR' | 'DESACTIVADA';

const ESTADO: Record<EstadoTablet, { texto: string; clase: string }> = {
  EN_LINEA: { texto: 'En línea', clase: 'ok' },
  SIN_CONEXION: { texto: 'Sin conexión', clase: 'error' },
  SIN_VINCULAR: { texto: 'Sin vincular', clase: 'neutro' },
  DESACTIVADA: { texto: 'Desactivada', clase: 'neutro' },
};

const FECHA_HORA = new Intl.DateTimeFormat('es-MX', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' });
const HORA = new Intl.DateTimeFormat('es-MX', { hour: '2-digit', minute: '2-digit' });

interface Tarjeta {
  d: Dispositivo;
  estado: EstadoTablet;
  estadoTexto: string;
  estadoClase: string;
  bateria: string;
  bateriaBaja: boolean;
  cola: string;
  colaAlta: boolean;
  version: string;
  detalle: string;
  /** "En línea · hace 40 s". */
  conexion: string;
}

type Filtro = 'TODOS' | 'TABLET' | 'CUADRILLA';

/** Vigencia del código de vinculación (la API lo genera por 30 minutos). */
const VIGENCIA_CODIGO_S = 30 * 60;

/** "hace 40 s", "hace 2 h", "hace 3 días". */
function hace(iso: string | null, ahora: number): string {
  if (!iso) {
    return 'nunca';
  }
  const s = Math.max(0, Math.round((ahora - new Date(iso).getTime()) / 1000));
  if (s < 60) {
    return `hace ${s} s`;
  }
  if (s < 3600) {
    return `hace ${Math.floor(s / 60)} min`;
  }
  if (s < 86400) {
    return `hace ${Math.floor(s / 3600)} h`;
  }
  const dias = Math.floor(s / 86400);
  return `hace ${dias} ${dias === 1 ? 'día' : 'días'}`;
}

@Component({
  selector: 'app-tablets',
  imports: [ReactiveFormsModule, PanelLateral, ConsolaIcono, SalidaKioscoTarjeta],
  templateUrl: './tablets.html',
  styleUrl: './tablets.scss',
})
export class TabletsPagina implements OnInit {
  private readonly api = inject(ConfigApi);
  private readonly avisos = inject(AvisoService);
  private readonly destroyRef = inject(DestroyRef);
  /** Solo los administradores de RH configuran el PIN de salida del modo kiosco. */
  protected readonly esRh = inject(AuthService).esRh;

  protected readonly dispositivos = signal<Dispositivo[]>([]);
  protected readonly sucursales = signal<Sucursal[]>([]);
  protected readonly cargando = signal(true);
  protected readonly ocupado = signal<number | null>(null);
  protected readonly filtro = signal<Filtro>('TODOS');
  protected readonly menuId = signal<number | null>(null);
  protected readonly ayudaAbierta = signal(false);
  protected readonly panelAlta = signal(false);
  /** Reloj de la pantalla (cada segundo): mueve los "hace…" y la cuenta regresiva del código. */
  protected readonly ahora = signal(Date.now());

  /** Último código generado; se muestra una sola vez. */
  protected readonly codigo = signal<CodigoVinculacion | null>(null);

  protected readonly tarjetas = computed<Tarjeta[]>(() => {
    const ahora = this.ahora();
    return [...this.dispositivos()]
      .sort((a, b) => Number(b.activo) - Number(a.activo) || a.tipo.localeCompare(b.tipo) || a.codigo.localeCompare(b.codigo))
      .map((d) => {
        const estado: EstadoTablet = !d.activo
          ? 'DESACTIVADA'
          : !d.vinculado
            ? 'SIN_VINCULAR'
            : d.enLinea
              ? 'EN_LINEA'
              : 'SIN_CONEXION';
        const conDatos = d.vinculado;
        const cola = d.pendientesCola ?? 0;
        let detalle: string;
        if (estado === 'SIN_VINCULAR') {
          detalle = d.tipo === 'TABLET'
            ? 'Esperando que se teclee el código de vinculación en la tablet.'
            : 'Esperando que se escriba el código en la app del celular.';
        } else if (estado === 'DESACTIVADA') {
          detalle = 'No puede registrar checadas. Reactívalo para volver a usarlo.';
        } else {
          detalle = `Última conexión ${hace(d.ultimaConexion, ahora)}`;
          if (d.vinculadoEn) {
            detalle += ` · vinculado el ${FECHA_HORA.format(new Date(d.vinculadoEn))}`;
          }
          if (estado === 'SIN_CONEXION' && cola > 0) {
            detalle += ` · tiene ${cola} ${cola === 1 ? 'checada guardada' : 'checadas guardadas'} que enviará al volver la red`;
          }
        }
        return {
          d,
          estado,
          // Sin conexión: cuánto lleva, que es lo primero que importa al verla en rojo.
          estadoTexto: estado === 'SIN_CONEXION' && d.ultimaConexion
            ? `${ESTADO[estado].texto} · ${hace(d.ultimaConexion, ahora).replace(/^hace /, '')}`
            : ESTADO[estado].texto,
          estadoClase: ESTADO[estado].clase,
          bateria: conDatos && d.bateria !== null ? `${d.bateria} %` : '—',
          bateriaBaja: conDatos && d.bateria !== null && d.bateria <= 20,
          cola: conDatos ? String(cola) : '—',
          colaAlta: conDatos && cola > 0,
          version: d.versionApp ?? '—',
          detalle,
          conexion:
            estado === 'EN_LINEA' || estado === 'SIN_CONEXION'
              ? `${ESTADO[estado].texto} · ${hace(d.ultimaConexion, ahora)}`
              : ESTADO[estado].texto,
        };
      });
  });

  protected readonly resumen = computed(() => {
    const t = this.tarjetas();
    const vinculados = t.filter((x) => x.estado === 'EN_LINEA' || x.estado === 'SIN_CONEXION');
    return {
      enLinea: t.filter((x) => x.estado === 'EN_LINEA').length,
      sinConexion: t.filter((x) => x.estado === 'SIN_CONEXION').length,
      total: t.filter((x) => x.estado !== 'DESACTIVADA').length,
      vinculados: vinculados.length,
      cola: vinculados.reduce((n, x) => n + (x.d.pendientesCola ?? 0), 0),
      bateriaBaja: t.filter((x) => x.estado !== 'DESACTIVADA' && x.bateriaBaja).length,
      tablets: t.filter((x) => x.d.tipo === 'TABLET').length,
      cuadrillas: t.filter((x) => x.d.tipo === 'CUADRILLA').length,
    };
  });

  /** Por sucursal (si hay más de una), con el filtro de tipo. */
  protected readonly grupos = computed(() => {
    const f = this.filtro();
    const lista = this.tarjetas().filter((t) => f === 'TODOS' || t.d.tipo === f);
    const mapa = new Map<string, Tarjeta[]>();
    for (const t of lista) {
      const l = mapa.get(t.d.sucursal) ?? [];
      l.push(t);
      mapa.set(t.d.sucursal, l);
    }
    return [...mapa.entries()]
      .sort((a, b) => a[0].localeCompare(b[0], 'es'))
      .map(([sucursal, tarjetas]) => ({ sucursal, tarjetas }));
  });

  protected readonly variasSucursales = computed(() => new Set(this.dispositivos().map((d) => d.sucursalId)).size > 1);

  protected readonly vistaCodigo = computed(() => {
    const c = this.codigo();
    if (!c) {
      return null;
    }
    const restante = Math.max(0, Math.round((new Date(c.expira).getTime() - this.ahora()) / 1000));
    return {
      tablet: c.dispositivo.codigo,
      codigo: c.codigoVinculacion,
      vence: HORA.format(new Date(c.expira)),
      restante: `${Math.floor(restante / 60)}:${String(restante % 60).padStart(2, '0')}`,
      vencido: restante === 0,
      pct: Math.min(100, Math.round((restante / VIGENCIA_CODIGO_S) * 100)),
      tipo: c.dispositivo.tipo,
    };
  });

  // ---------- Alta ----------
  protected readonly guardando = signal(false);
  protected readonly errorAlta = signal<string | null>(null);
  protected readonly erroresCampo = signal<Record<string, string>>({});
  protected readonly form = inject(FormBuilder).nonNullable.group({
    tipo: ['TABLET' as 'TABLET' | 'CUADRILLA'],
    codigo: ['', [Validators.required, Validators.pattern(/^[A-Z0-9-]{2,20}$/)]],
    nombre: ['', Validators.maxLength(80)],
    sucursalId: [0, Validators.min(1)],
  });

  /** Tipo elegido en la ventana de alta (cambia textos y el código sugerido). */
  protected readonly tipoAlta = signal<'TABLET' | 'CUADRILLA'>('TABLET');

  ngOnInit(): void {
    void this.cargar();
    void this.api.sucursales().then((s) => this.sucursales.set(s.filter((x) => x.activo))).catch(() => undefined);

    const reloj = setInterval(() => this.ahora.set(Date.now()), 1000);
    // El estado de las tablets se refresca solo cada 30 s.
    const refresco = setInterval(() => void this.cargar(true), 30_000);
    this.destroyRef.onDestroy(() => {
      clearInterval(reloj);
      clearInterval(refresco);
    });
  }

  private async cargar(silencioso = false): Promise<void> {
    if (!silencioso) {
      this.cargando.set(true);
    }
    try {
      this.dispositivos.set(await this.api.dispositivos());
    } catch (err) {
      if (!silencioso) {
        this.avisos.error(err);
      }
    } finally {
      this.cargando.set(false);
    }
  }

  protected abrirAlta(): void {
    const unica = this.sucursales().length === 1 ? this.sucursales()[0].sucursalId : 0;
    this.tipoAlta.set('TABLET');
    this.form.reset({ tipo: 'TABLET', codigo: this.siguienteCodigo('TABLET'), nombre: '', sucursalId: unica });
    this.errorAlta.set(null);
    this.erroresCampo.set({});
    this.panelAlta.set(true);
  }

  /** ENT-03 para tablets, CUA-01 para celulares de cuadrilla. */
  private siguienteCodigo(tipo: 'TABLET' | 'CUADRILLA'): string {
    const prefijo = tipo === 'TABLET' ? 'ENT' : 'CUA';
    const n = this.dispositivos().filter((d) => d.tipo === tipo).length + 1;
    return `${prefijo}-${String(n).padStart(2, '0')}`;
  }

  protected elegirTipo(tipo: 'TABLET' | 'CUADRILLA'): void {
    const anterior = this.form.controls.tipo.value;
    this.form.controls.tipo.setValue(tipo);
    this.tipoAlta.set(tipo);
    // Si el código era el sugerido, se cambia al del nuevo tipo.
    if (this.form.controls.codigo.value === this.siguienteCodigo(anterior)) {
      this.form.controls.codigo.setValue(this.siguienteCodigo(tipo));
    }
  }

  protected cerrarAlta(): void {
    this.panelAlta.set(false);
  }

  protected alternarMenu(id: number, ev: Event): void {
    ev.stopPropagation();
    this.menuId.set(this.menuId() === id ? null : id);
  }

  /** Fuerza mayúsculas en el código mientras se escribe. */
  protected mayusculas(): void {
    const c = this.form.controls.codigo;
    const v = c.value.toUpperCase().replace(/\s/g, '-');
    if (v !== c.value) {
      c.setValue(v);
    }
  }

  protected invalido(campo: 'codigo' | 'sucursalId'): boolean {
    const c = this.form.controls[campo];
    return (c.invalid && c.touched) || !!this.erroresCampo()[campo];
  }

  protected async registrar(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    this.guardando.set(true);
    this.errorAlta.set(null);
    this.erroresCampo.set({});
    try {
      const r = await this.api.crearDispositivo({
        codigo: v.codigo.trim(),
        nombre: v.nombre.trim() || null,
        sucursalId: Number(v.sucursalId),
        tipo: v.tipo,
      });
      this.avisos.ok(v.tipo === 'TABLET'
        ? 'Tablet registrada. Teclea el código en la tablet.'
        : 'Celular de cuadrilla registrado. Escribe el código en la app del celular.');
      this.codigo.set(r.data!);
      this.dispositivos.update((l) => [...l, r.data!.dispositivo]);
      this.panelAlta.set(false);
    } catch (err) {
      if (err instanceof UiApiError) {
        this.errorAlta.set(err.message);
        this.erroresCampo.set(err.fieldErrors);
      } else {
        this.avisos.error(err);
      }
    } finally {
      this.guardando.set(false);
    }
  }

  protected async nuevoCodigo(t: Tarjeta): Promise<void> {
    this.menuId.set(null);
    if (t.d.vinculado && !confirm(`¿Generar un código nuevo para ${t.d.codigo}? La tablet que la usa ahora quedará desvinculada hasta que teclees el código.`)) {
      return;
    }
    this.ocupado.set(t.d.dispositivoId);
    try {
      const r = await this.api.nuevoCodigo(t.d.dispositivoId);
      this.avisos.ok(t.d.vinculado ? 'Código nuevo listo. La tablet anterior quedó desvinculada.' : 'Código nuevo listo.');
      this.codigo.set(r.data!);
      this.dispositivos.update((l) => l.map((d) => (d.dispositivoId === t.d.dispositivoId ? r.data!.dispositivo : d)));
    } catch (err) {
      this.avisos.error(err);
    } finally {
      this.ocupado.set(null);
    }
  }

  protected async cambiarEstado(t: Tarjeta): Promise<void> {
    this.menuId.set(null);
    const activar = !t.d.activo;
    if (!activar && !confirm(`¿Desactivar ${t.d.codigo}? Dejará de poder registrar checadas (por ejemplo, si se perdió).`)) {
      return;
    }
    this.ocupado.set(t.d.dispositivoId);
    try {
      const r = await this.api.estadoDispositivo(t.d.dispositivoId, activar);
      this.avisos.ok(mensajeDe(r, activar ? 'Tablet reactivada.' : 'Tablet desactivada.'));
      this.dispositivos.update((l) => l.map((d) => (d.dispositivoId === t.d.dispositivoId ? r.data! : d)));
      if (!activar && this.codigo()?.dispositivo.dispositivoId === t.d.dispositivoId) {
        this.codigo.set(null);
      }
    } catch (err) {
      this.avisos.error(err);
    } finally {
      this.ocupado.set(null);
    }
  }

  protected ocultarCodigo(): void {
    this.codigo.set(null);
  }
}
