import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { Router } from '@angular/router';
import { AvisoService } from '../../../core/ui/aviso.service';
import { ConsolaApi } from '../nucleo/consola.api';
import { ConsolaAuthService } from '../nucleo/consola-auth.service';
import { ConsolaIcono } from '../nucleo/consola-icono';
import { EstadoSolicitud, MotivoSolicitud, SolicitudCambio, SolicitudConsola } from '../nucleo/consola.models';
import { fechaHora, haceCuanto } from '../nucleo/formato-consola';
import { SolicitudesNuevas } from '../nucleo/solicitudes-nuevas.service';

type Filtro = EstadoSolicitud | 'TODAS';

const FILTROS: { id: Filtro; texto: string }[] = [
  { id: 'NUEVA', texto: 'Nuevas' },
  { id: 'CONTACTADA', texto: 'Contactadas' },
  { id: 'CLIENTE', texto: 'Clientes' },
  { id: 'DESCARTADA', texto: 'Descartadas' },
  { id: 'TODAS', texto: 'Todas' },
];

const ESTADOS: { id: EstadoSolicitud; texto: string }[] = [
  { id: 'NUEVA', texto: 'Nueva' },
  { id: 'CONTACTADA', texto: 'Contactada' },
  { id: 'CLIENTE', texto: 'Ya es cliente' },
  { id: 'DESCARTADA', texto: 'Descartada' },
];

const MOTIVOS: Record<MotivoSolicitud, { texto: string; clase: string }> = {
  DEMO: { texto: 'Demostración', clase: 'info' },
  PREGUNTA: { texto: 'Pregunta', clase: 'lila' },
  SOPORTE: { texto: 'Soporte', clase: 'aviso' },
};

function normalizar(s: string): string {
  return s.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().trim();
}

/** Solo los 10 dígitos de un teléfono de México (quita +52, espacios y guiones). */
function digitos(tel: string): string {
  const d = tel.replace(/\D/g, '');
  return d.length > 10 ? d.slice(-10) : d;
}

/**
 * Lo que llega del formulario de presentechecador.mx: lista con pestañas por estado a la izquierda y, a la
 * derecha, los datos con botones para escribir por WhatsApp, llamar o mandar correo, el estado y una nota interna.
 */
@Component({
  selector: 'app-consola-solicitudes',
  imports: [ConsolaIcono],
  templateUrl: './consola-solicitudes.html',
  styleUrl: './consola-solicitudes.scss',
})
export class ConsolaSolicitudes implements OnInit {
  private readonly api = inject(ConsolaApi);
  private readonly avisos = inject(AvisoService);
  private readonly router = inject(Router);
  private readonly nuevas = inject(SolicitudesNuevas);
  protected readonly auth = inject(ConsolaAuthService);

  protected readonly fechaHora = fechaHora;
  protected readonly haceCuanto = haceCuanto;
  protected readonly filtros = FILTROS;
  protected readonly estados = ESTADOS;
  protected readonly motivos = MOTIVOS;

  protected readonly solicitudes = signal<SolicitudConsola[]>([]);
  protected readonly cargando = signal(true);
  protected readonly guardando = signal(false);
  protected readonly filtro = signal<Filtro>('NUEVA');
  protected readonly motivo = signal<MotivoSolicitud | ''>('');
  protected readonly busqueda = signal('');
  protected readonly seleccionadaId = signal<number | null>(null);
  /** Nota que se está escribiendo; se guarda al salir del campo. */
  protected readonly borradorNota = signal('');

  protected readonly puedeCambiar = computed(() => this.auth.puede('ALTA'));

  protected readonly conteos = computed(() => {
    const c: Record<Filtro, number> = { NUEVA: 0, CONTACTADA: 0, CLIENTE: 0, DESCARTADA: 0, TODAS: 0 };
    for (const s of this.solicitudes()) {
      c[s.estado]++;
      c.TODAS++;
    }
    return c;
  });

  protected readonly visibles = computed(() => {
    const f = this.filtro();
    const m = this.motivo();
    const q = normalizar(this.busqueda());
    const qDigitos = this.busqueda().replace(/\D/g, '');
    return this.solicitudes().filter(
      (s) =>
        (f === 'TODAS' || s.estado === f) &&
        (!m || s.motivo === m) &&
        (!q ||
          normalizar(`${s.empresa} ${s.nombre} ${s.correo ?? ''}`).includes(q) ||
          (qDigitos.length >= 3 && s.telefono.replace(/\D/g, '').includes(qDigitos))),
    );
  });

  protected readonly sel = computed(() => this.solicitudes().find((s) => s.solicitudId === this.seleccionadaId()) ?? null);

  async ngOnInit(): Promise<void> {
    await this.cargar();
  }

  protected async cargar(): Promise<void> {
    this.cargando.set(true);
    try {
      const lista = await this.api.solicitudes();
      this.solicitudes.set(lista);
      this.nuevas.total.set(lista.filter((s) => s.estado === 'NUEVA').length);
      // En computadora se abre la primera; en celular el panel tapa la lista, así que no.
      if (this.seleccionadaId() === null && window.innerWidth > 1100 && this.visibles().length > 0) {
        this.seleccionar(this.visibles()[0]);
      }
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.cargando.set(false);
    }
  }

  protected seleccionar(s: SolicitudConsola): void {
    this.seleccionadaId.set(s.solicitudId);
    this.borradorNota.set(s.nota ?? '');
  }

  protected cerrar(): void {
    this.seleccionadaId.set(null);
  }

  protected motivoDe(s: SolicitudConsola): { texto: string; clase: string } {
    return MOTIVOS[s.motivo] ?? { texto: s.motivo, clase: 'neutro' };
  }

  protected estadoTexto(e: EstadoSolicitud): string {
    return ESTADOS.find((x) => x.id === e)?.texto ?? e;
  }

  protected whatsapp(s: SolicitudConsola): string {
    const texto = `Hola ${s.nombre.split(' ')[0]}, te escribo de Presente por tu solicitud en presentechecador.mx.`;
    return `https://wa.me/52${digitos(s.telefono)}?text=${encodeURIComponent(texto)}`;
  }

  protected telefono(s: SolicitudConsola): string {
    return `tel:+52${digitos(s.telefono)}`;
  }

  protected correo(s: SolicitudConsola): string {
    return `mailto:${s.correo}?subject=${encodeURIComponent('Presente · tu solicitud en presentechecador.mx')}`;
  }

  /** CDMX, Guadalajara y Monterrey: "55 1234 5678"; el resto del país: "954 123 4567". */
  protected telefonoBonito(tel: string): string {
    const d = digitos(tel);
    if (d.length !== 10) {
      return tel;
    }
    return ['55', '56', '33', '81'].includes(d.slice(0, 2))
      ? `${d.slice(0, 2)} ${d.slice(2, 6)} ${d.slice(6)}`
      : `${d.slice(0, 3)} ${d.slice(3, 6)} ${d.slice(6)}`;
  }

  /** Para el alta: lleva la empresa, el correo y cuántos empleados a "Nueva empresa". */
  protected darDeAlta(s: SolicitudConsola): void {
    // El rango del formulario se vuelve el tope de empleados estimados ("50+" se queda en 50 para ajustarlo).
    const tope: Record<string, number> = { '1-5': 5, '6-10': 10, '11-25': 25, '26-50': 50, '50+': 50 };
    void this.router.navigate(['/consola/empresas/nueva'], {
      queryParams: {
        solicitud: s.solicitudId,
        nombre: s.empresa,
        contacto: s.nombre,
        correo: s.correo ?? undefined,
        empleados: (s.empleados && tope[s.empleados]) || undefined,
      },
    });
  }

  protected async cambiarEstado(s: SolicitudConsola, estado: string): Promise<void> {
    if (estado === s.estado) {
      return;
    }
    await this.guardar(s, { estado: estado as EstadoSolicitud }, `Marcada como "${this.estadoTexto(estado as EstadoSolicitud)}".`);
  }

  protected async guardarNota(s: SolicitudConsola): Promise<void> {
    const nota = this.borradorNota().trim();
    if (nota === (s.nota ?? '')) {
      return;
    }
    await this.guardar(s, { nota }, 'Nota guardada.');
  }

  private async guardar(s: SolicitudConsola, cambio: SolicitudCambio, ok: string): Promise<void> {
    this.guardando.set(true);
    try {
      const r = await this.api.actualizarSolicitud(s.solicitudId, cambio);
      const nueva = r.data;
      if (nueva) {
        this.solicitudes.update((l) => l.map((x) => (x.solicitudId === nueva.solicitudId ? nueva : x)));
        this.nuevas.total.set(this.conteos().NUEVA);
      }
      this.avisos.ok(ok);
    } catch (e) {
      this.avisos.error(e);
      // Regresa el campo a lo que hay guardado.
      this.borradorNota.set(s.nota ?? '');
      this.solicitudes.update((l) => [...l]);
    } finally {
      this.guardando.set(false);
    }
  }

  protected leerValor(e: Event): string {
    return (e.target as HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement).value;
  }
}
