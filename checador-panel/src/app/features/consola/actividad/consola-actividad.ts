import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AvisoService } from '../../../core/ui/aviso.service';
import { ConsolaApi } from '../nucleo/consola.api';
import { ConsolaIcono } from '../nucleo/consola-icono';
import { ActividadConsola, ROL_TEXTO } from '../nucleo/consola.models';

type Categoria = 'TODO' | 'COBRANZA' | 'EMPRESAS' | 'ACCESOS' | 'EQUIPO';
type Tono = 'ok' | 'info' | 'error' | 'aviso' | 'lila' | 'neutro';

interface TipoAccion {
  texto: string;
  categoria: Exclude<Categoria, 'TODO'>;
  icono: string;
  tono: Tono;
}

/** Cómo se lee, se agrupa y se pinta cada acción. */
const ACCIONES: Record<string, TipoAccion> = {
  PAGO: { texto: 'registró un pago', categoria: 'COBRANZA', icono: 'pago', tono: 'ok' },
  PLAN_CAMBIO: { texto: 'cambió el plan', categoria: 'COBRANZA', icono: 'plan', tono: 'info' },
  EQUIPO_PROPIEDAD: { texto: 'cambió un equipo (rentado o propio)', categoria: 'COBRANZA', icono: 'tableta', tono: 'info' },
  EQUIPOS_CONFIRMADOS: { texto: 'revisó los equipos rentados', categoria: 'COBRANZA', icono: 'tableta', tono: 'info' },
  EMPRESA_ALTA: { texto: 'dio de alta la empresa', categoria: 'EMPRESAS', icono: 'empresas', tono: 'ok' },
  EMPRESA_SUSPENDIDA: { texto: 'suspendió la empresa', categoria: 'EMPRESAS', icono: 'pausa', tono: 'error' },
  EMPRESA_REACTIVADA: { texto: 'reactivó la empresa', categoria: 'EMPRESAS', icono: 'reanudar', tono: 'ok' },
  ACCESO_RH_RESTABLECIDO: { texto: 'restableció el acceso del titular', categoria: 'ACCESOS', icono: 'llave', tono: 'aviso' },
  CONTADOR_ALTA: { texto: 'dio de alta a una contadora', categoria: 'ACCESOS', icono: 'contadores', tono: 'aviso' },
  CONTADOR_CAMBIO: { texto: 'cambió a una contadora', categoria: 'ACCESOS', icono: 'contadores', tono: 'aviso' },
  CONTADOR_CONTRASENA: { texto: 'generó contraseña de una contadora', categoria: 'ACCESOS', icono: 'llave', tono: 'aviso' },
  USUARIO_CONSOLA_ALTA: { texto: 'creó un usuario de la consola', categoria: 'EQUIPO', icono: 'usuarioMas', tono: 'lila' },
  USUARIO_CONSOLA_CAMBIO: { texto: 'cambió un usuario de la consola', categoria: 'EQUIPO', icono: 'equipo', tono: 'lila' },
  SOLICITUD_ESTADO: { texto: 'cambió el estado de una solicitud', categoria: 'EMPRESAS', icono: 'mensaje', tono: 'info' },
  SOLICITUD_NOTA: { texto: 'anotó en una solicitud', categoria: 'EMPRESAS', icono: 'mensaje', tono: 'neutro' },
  USUARIO_CONSOLA_CONTRASENA: { texto: 'generó contraseña de un usuario de la consola', categoria: 'EQUIPO', icono: 'llave', tono: 'lila' },
};

const DESCONOCIDA = (accion: string): TipoAccion => ({ texto: accion.toLowerCase().replace(/_/g, ' '), categoria: 'EQUIPO', icono: 'actividad', tono: 'neutro' });

const CATEGORIAS: { id: Categoria; texto: string }[] = [
  { id: 'TODO', texto: 'Todo' },
  { id: 'COBRANZA', texto: 'Cobranza' },
  { id: 'EMPRESAS', texto: 'Empresas' },
  { id: 'ACCESOS', texto: 'Accesos' },
  { id: 'EQUIPO', texto: 'Equipo' },
];

const HORA = new Intl.DateTimeFormat('es-MX', { hour: '2-digit', minute: '2-digit' });
const DIA = new Intl.DateTimeFormat('es-MX', { weekday: 'long', day: 'numeric', month: 'short' });
const DIA_ANIO = new Intl.DateTimeFormat('es-MX', { weekday: 'long', day: 'numeric', month: 'short', year: 'numeric' });

function claveDia(d: Date): string {
  return `${d.getFullYear()}-${d.getMonth()}-${d.getDate()}`;
}

function sinAcentos(s: string): string {
  return s.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase();
}

interface Evento {
  a: ActividadConsola;
  tipo: TipoAccion;
  hora: string;
  extra: string;
}

/** Quién hizo qué en la consola (últimas 200 acciones), como línea de tiempo por día. Solo el Dueño la ve. */
@Component({
  selector: 'app-consola-actividad',
  imports: [RouterLink, ConsolaIcono],
  templateUrl: './consola-actividad.html',
  styleUrl: './consola-actividad.scss',
})
export class ConsolaActividad implements OnInit {
  private readonly api = inject(ConsolaApi);
  private readonly avisos = inject(AvisoService);

  protected readonly ROL_TEXTO = ROL_TEXTO;
  protected readonly categorias = CATEGORIAS;

  protected readonly registros = signal<ActividadConsola[]>([]);
  protected readonly cargando = signal(true);
  protected readonly busqueda = signal('');
  protected readonly categoria = signal<Categoria>('TODO');
  protected readonly persona = signal('');

  private readonly eventos = computed<Evento[]>(() =>
    this.registros().map((a) => {
      const tipo = ACCIONES[a.accion] ?? DESCONOCIDA(a.accion);
      const extra = [a.empresaId ? null : a.empresa, a.detalle].filter((x): x is string => !!x).join(' · ');
      return { a, tipo, hora: HORA.format(new Date(a.fecha)), extra };
    }),
  );

  protected readonly personas = computed(() => [...new Set(this.registros().map((a) => a.admin))].sort((x, y) => x.localeCompare(y, 'es')));

  protected readonly conteos = computed(() => {
    const c: Record<Categoria, number> = { TODO: 0, COBRANZA: 0, EMPRESAS: 0, ACCESOS: 0, EQUIPO: 0 };
    for (const e of this.porPersonaYTexto()) {
      c.TODO++;
      c[e.tipo.categoria]++;
    }
    return c;
  });

  /** Filtro por persona y texto (los conteos de las pestañas salen de aquí). */
  private readonly porPersonaYTexto = computed(() => {
    const q = sinAcentos(this.busqueda().trim());
    const p = this.persona();
    return this.eventos().filter(
      (e) =>
        (!p || e.a.admin === p) &&
        (!q || [e.tipo.texto, e.a.admin, e.a.empresa ?? '', e.a.detalle ?? ''].some((x) => sinAcentos(x).includes(q))),
    );
  });

  protected readonly filtrados = computed(() => {
    const cat = this.categoria();
    return this.porPersonaYTexto().filter((e) => cat === 'TODO' || e.tipo.categoria === cat);
  });

  /** Agrupados por día local: "Hoy", "Ayer" o la fecha. */
  protected readonly dias = computed(() => {
    const hoy = new Date();
    const ayer = new Date();
    ayer.setDate(hoy.getDate() - 1);
    const kHoy = claveDia(hoy);
    const kAyer = claveDia(ayer);
    const grupos: { clave: string; titulo: string; eventos: Evento[] }[] = [];
    for (const e of this.filtrados()) {
      const d = new Date(e.a.fecha);
      const k = claveDia(d);
      let g = grupos[grupos.length - 1];
      if (!g || g.clave !== k) {
        const fechaTexto = (d.getFullYear() === hoy.getFullYear() ? DIA : DIA_ANIO).format(d);
        const titulo = k === kHoy ? `Hoy · ${fechaTexto}` : k === kAyer ? `Ayer · ${fechaTexto}` : fechaTexto;
        g = { clave: k, titulo: titulo.charAt(0).toUpperCase() + titulo.slice(1), eventos: [] };
        grupos.push(g);
      }
      g.eventos.push(e);
    }
    return grupos;
  });

  protected readonly hayFiltro = computed(() => !!this.busqueda().trim() || !!this.persona() || this.categoria() !== 'TODO');

  ngOnInit(): void {
    void this.cargar();
  }

  protected async cargar(): Promise<void> {
    this.cargando.set(true);
    try {
      const l = await this.api.actividad();
      this.registros.set([...l].sort((x, y) => y.fecha.localeCompare(x.fecha)));
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.cargando.set(false);
    }
  }

  protected limpiar(): void {
    this.busqueda.set('');
    this.persona.set('');
    this.categoria.set('TODO');
  }

  protected leerValor(e: Event): string {
    return (e.target as HTMLInputElement | HTMLSelectElement).value;
  }
}
