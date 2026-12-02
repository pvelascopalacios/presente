import { Component, computed, inject, OnInit, signal, viewChild } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import QRCode from 'qrcode';
import { mensajeDe } from '../../../core/api/api-http.service';
import { UiApiError } from '../../../core/api/api.models';
import { PrivacidadApi } from '../../../core/data/privacidad.api';
import { AvisoPrivacidad, Privacidad } from '../../../core/models/privacidad.models';
import { AvisoService } from '../../../core/ui/aviso.service';
import { Modal } from '../../../shared/modal/modal';

const FECHA = new Intl.DateTimeFormat('es-MX', { day: '2-digit', month: '2-digit', year: 'numeric' });

/**
 * Aviso de privacidad integral (LFPDPPP). La empresa llena sus datos; al publicar, el acuerdo de registro
 * se vuelve a publicar con el aviso incluido y la tablet pide firmarlo la próxima vez que cada quien cheque.
 */
@Component({
  selector: 'app-aviso-privacidad',
  imports: [ReactiveFormsModule, Modal],
  templateUrl: './aviso-privacidad.html',
  styleUrl: './aviso-privacidad.scss',
})
export class AvisoPrivacidadComponent implements OnInit {
  private readonly api = inject(PrivacidadApi);
  private readonly avisos = inject(AvisoService);

  private readonly modalTexto = viewChild.required<Modal>('modalTexto');
  private readonly modalQr = viewChild.required<Modal>('modalQr');

  protected readonly estado = signal<Privacidad | null>(null);
  protected readonly cargando = signal(true);
  protected readonly guardando = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly textoVisible = signal<AvisoPrivacidad | null>(null);
  protected readonly qr = signal<string | null>(null);

  protected readonly form = inject(FormBuilder).nonNullable.group({
    responsable: ['', [Validators.required, Validators.minLength(3)]],
    domicilio: ['', [Validators.required, Validators.minLength(5)]],
    correoArco: ['', [Validators.required, Validators.email]],
    encargado: ['', [Validators.required, Validators.minLength(3)]],
  });

  protected readonly vigente = computed(() => this.estado()?.vigente ?? null);
  protected readonly siguiente = computed(() => (this.vigente()?.version ?? 0) + 1);

  ngOnInit(): void {
    void this.cargar();
  }

  protected async cargar(): Promise<void> {
    this.cargando.set(true);
    try {
      const e = await this.api.estado();
      this.estado.set(e);
      const v = e.vigente;
      if (v) {
        this.form.reset({ responsable: v.responsable, domicilio: v.domicilio, correoArco: v.correoArco, encargado: v.encargado });
      }
    } catch (err) {
      this.avisos.error(err);
    } finally {
      this.cargando.set(false);
    }
  }

  protected async publicar(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    this.guardando.set(true);
    this.error.set(null);
    try {
      const r = await this.api.publicarAviso({
        responsable: v.responsable.trim(),
        domicilio: v.domicilio.trim(),
        correoArco: v.correoArco.trim(),
        encargado: v.encargado.trim(),
      });
      this.estado.set(r.data ?? null);
      this.avisos.ok(mensajeDe(r, 'Aviso publicado.'));
    } catch (e) {
      this.error.set(e instanceof UiApiError ? e.message : 'No se pudo publicar el aviso.');
    } finally {
      this.guardando.set(false);
    }
  }

  protected verTexto(a: AvisoPrivacidad): void {
    this.textoVisible.set(a);
    this.modalTexto().abrir();
  }

  protected async abrirQr(): Promise<void> {
    const liga = this.estado()?.ligaPublica;
    if (!liga) {
      return;
    }
    try {
      this.qr.set(await QRCode.toDataURL(liga, { width: 360, margin: 1 }));
      this.modalQr().abrir();
    } catch {
      this.avisos.info('No se pudo generar el código QR.');
    }
  }

  protected imprimir(): void {
    window.print();
  }

  protected fecha(iso: string): string {
    return FECHA.format(new Date(iso));
  }

  protected invalido(campo: 'responsable' | 'domicilio' | 'correoArco' | 'encargado'): boolean {
    const c = this.form.controls[campo];
    return c.invalid && c.touched;
  }
}
