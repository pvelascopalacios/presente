import { Component, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AvisosApi } from '../../../core/data/avisos.api';
import { BajaAviso, TipoAviso } from '../../../core/models/avisos.models';
import { UiApiError } from '../../../core/api/api.models';

const NOMBRES: Record<TipoAviso, string> = {
  RESUMEN_DIA: 'el resumen del día',
  EXTRA: 'las alertas de horas extra',
  SOLICITUDES: 'los avisos de solicitudes del portal',
  SEMANAL: 'el resumen semanal',
  EQUIPOS: 'los avisos de equipos sin conexión',
  TODOS: 'todos los avisos por correo',
};

/** Página pública a la que lleva "Dejar de recibirlo" en los correos. Pide confirmar antes de dar de baja. */
@Component({
  selector: 'app-baja-aviso',
  imports: [RouterLink],
  templateUrl: './baja-aviso.html',
  styleUrl: './baja-aviso.scss',
})
export class BajaAvisoPagina implements OnInit {
  private readonly api = inject(AvisosApi);
  private readonly ruta = inject(ActivatedRoute);

  protected readonly datos = signal<BajaAviso | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly enviando = signal(false);
  private token = '';
  private tipo: TipoAviso = 'TODOS';

  async ngOnInit(): Promise<void> {
    const q = this.ruta.snapshot.queryParamMap;
    this.token = q.get('t') ?? '';
    const t = (q.get('tipo') ?? 'TODOS') as TipoAviso;
    this.tipo = t in NOMBRES ? t : 'TODOS';
    if (!this.token) {
      this.error.set('A esta liga le falta información. Entra al panel para cambiar tus avisos.');
      return;
    }
    try {
      this.datos.set(await this.api.verBaja(this.token, this.tipo));
    } catch (e) {
      this.error.set(e instanceof UiApiError ? e.message : 'No se pudo completar. Intenta de nuevo.');
    }
  }

  protected nombre(t: TipoAviso): string {
    return NOMBRES[t] ?? NOMBRES.TODOS;
  }

  protected async confirmar(todos: boolean): Promise<void> {
    this.enviando.set(true);
    try {
      this.datos.set(await this.api.confirmarBaja(this.token, todos ? 'TODOS' : this.tipo));
    } catch (e) {
      this.error.set(e instanceof UiApiError ? e.message : 'No se pudo completar. Intenta de nuevo.');
    } finally {
      this.enviando.set(false);
    }
  }
}
