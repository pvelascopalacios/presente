import { Component, computed, HostListener, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { EmpleadoApi } from '../../../core/data/empleado.api';
import {
  EstadoFilaImportacion,
  FilaImportacion,
  ResultadoImportacion,
  RevisionImportacion,
} from '../../../core/models/empleado.models';
import { AvisoService } from '../../../core/ui/aviso.service';
import { ConsolaIcono } from '../../consola/nucleo/consola-icono';

type Paso = 1 | 2 | 3;
type FiltroEstado = 'TODAS' | EstadoFilaImportacion;

/** Columnas de la plantilla, en orden (para regresar las filas con error en un CSV). */
const COLUMNAS = [
  'Número', 'Nombre', 'Apellido paterno', 'Apellido materno', 'Fecha de ingreso', 'Sucursal', 'Área', 'Puesto',
  'Turno', 'Número del jefe', 'Correo', 'Teléfono', 'Cómo checa', 'PIN', 'NSS', 'CURP', 'RFC', 'Registro patronal',
];
const TAMANO_MAXIMO = 2 * 1024 * 1024;

/**
 * Alta masiva de empleados en 3 pasos: plantilla → revisar (sin guardar) → guardar.
 * El archivo se manda dos veces (revisar e importar): el servidor no guarda nada entre un paso y otro.
 */
@Component({
  selector: 'app-importar-empleados',
  imports: [RouterLink, ConsolaIcono],
  templateUrl: './importar-empleados.html',
  styleUrl: './importar-empleados.scss',
})
export class ImportarEmpleados {
  private readonly api = inject(EmpleadoApi);
  private readonly avisos = inject(AvisoService);
  private readonly router = inject(Router);

  protected readonly paso = signal<Paso>(1);
  protected readonly archivo = signal<File | null>(null);
  protected readonly revision = signal<RevisionImportacion | null>(null);
  protected readonly resultado = signal<ResultadoImportacion | null>(null);
  protected readonly filtro = signal<FiltroEstado>('TODAS');
  protected readonly arrastrando = signal(false);
  protected readonly revisando = signal(false);
  protected readonly guardando = signal(false);
  protected readonly descargandoPlantilla = signal(false);
  protected readonly pdfDescargado = signal(false);
  protected readonly errorArchivo = signal<string | null>(null);

  protected readonly columnas = COLUMNAS;

  protected readonly filasVisibles = computed<FilaImportacion[]>(() => {
    const r = this.revision();
    const f = this.filtro();
    if (!r) {
      return [];
    }
    return f === 'TODAS' ? r.filas : r.filas.filter((x) => x.estado === f);
  });

  /** Filas que sí se guardan (listas + con aviso). */
  protected readonly porGuardar = computed(() => {
    const r = this.revision();
    return r ? r.listas + r.conAviso : 0;
  });

  protected readonly horaRevision = signal<string>('');

  // ---------------------------------------------------------------- paso 1

  protected async descargarPlantilla(): Promise<void> {
    this.descargandoPlantilla.set(true);
    try {
      await this.api.descargarPlantilla();
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.descargandoPlantilla.set(false);
    }
  }

  protected alElegir(ev: Event): void {
    const input = ev.target as HTMLInputElement;
    const f = input.files?.[0];
    input.value = ''; // permite volver a elegir el mismo archivo después de corregirlo
    if (f) {
      void this.revisar(f);
    }
  }

  protected alArrastrar(ev: DragEvent, encima: boolean): void {
    ev.preventDefault();
    this.arrastrando.set(encima);
  }

  protected alSoltar(ev: DragEvent): void {
    ev.preventDefault();
    this.arrastrando.set(false);
    const f = ev.dataTransfer?.files?.[0];
    if (f) {
      void this.revisar(f);
    }
  }

  private async revisar(f: File): Promise<void> {
    const nombre = f.name.toLowerCase();
    if (!nombre.endsWith('.xlsx') && !nombre.endsWith('.xls') && !nombre.endsWith('.csv')) {
      this.errorArchivo.set('El archivo debe ser Excel (.xlsx) o CSV.');
      return;
    }
    if (f.size > TAMANO_MAXIMO) {
      this.errorArchivo.set('El archivo pesa más de 2 MB. Divídelo en varios archivos.');
      return;
    }
    this.errorArchivo.set(null);
    this.revisando.set(true);
    try {
      const r = await this.api.revisarImportacion(f);
      this.archivo.set(f);
      this.revision.set(r);
      this.filtro.set(r.conError > 0 ? 'ERROR' : 'TODAS');
      this.horaRevision.set(new Date().toLocaleTimeString('es-MX', { hour: 'numeric', minute: '2-digit' }));
      this.paso.set(2);
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.revisando.set(false);
    }
  }

  // ---------------------------------------------------------------- paso 2

  protected cambiarArchivo(): void {
    this.paso.set(1);
    this.revision.set(null);
    this.archivo.set(null);
  }

  protected async guardar(): Promise<void> {
    const f = this.archivo();
    if (!f || this.porGuardar() === 0) {
      return;
    }
    this.guardando.set(true);
    try {
      const r = await this.api.importar(f);
      this.resultado.set(r.data ?? null);
      this.pdfDescargado.set(false);
      this.paso.set(3);
      this.avisos.ok(r.messages?.[0] ?? 'Empleados agregados.');
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.guardando.set(false);
    }
  }

  /** Las filas con error en CSV, con una columna de qué corregir, para arreglarlas y volver a subirlas. */
  protected descargarErrores(): void {
    const r = this.revision();
    if (!r) {
      return;
    }
    const filas = r.filas.filter((x) => x.estado === 'ERROR').sort((a, b) => a.fila - b.fila);
    const celda = (v: string) => (/[",;\n]/.test(v) ? `"${v.replace(/"/g, '""')}"` : v);
    const lineas = [
      [...COLUMNAS, 'Qué corregir'].map(celda).join(','),
      ...filas.map((x) => [...COLUMNAS.map((c) => x.original[c] ?? ''), x.mensajes.join(' ')].map(celda).join(',')),
    ];
    // BOM para que Excel abra bien los acentos
    const blob = new Blob(['﻿' + lineas.join('\r\n')], { type: 'text/csv;charset=utf-8' });
    this.bajar(blob, 'empleados-con-error.csv');
  }

  // ---------------------------------------------------------------- paso 3

  protected descargarPines(): void {
    const r = this.resultado();
    if (!r?.pinsPdf) {
      return;
    }
    const bytes = Uint8Array.from(atob(r.pinsPdf), (c) => c.charCodeAt(0));
    this.bajar(new Blob([bytes], { type: 'application/pdf' }), r.pinsPdfNombre ?? 'pines-empleados.pdf');
    this.pdfDescargado.set(true);
  }

  /** Los PIN no se vuelven a mostrar: se pregunta antes de salir sin bajar el PDF. */
  private puedeSalir(): boolean {
    const r = this.resultado();
    if (this.paso() !== 3 || !r?.pinsPdf || this.pdfDescargado()) {
      return true;
    }
    return confirm('No has descargado la lista de PINs y no se puede volver a generar. ¿Salir de todos modos?');
  }

  @HostListener('window:beforeunload', ['$event'])
  protected alCerrarVentana(ev: BeforeUnloadEvent): void {
    const r = this.resultado();
    if (this.paso() === 3 && r?.pinsPdf && !this.pdfDescargado()) {
      ev.preventDefault();
    }
  }

  protected verEmpleados(): void {
    if (this.puedeSalir()) {
      void this.router.navigate(['/empleados']);
    }
  }

  protected otroArchivo(): void {
    if (!this.puedeSalir()) {
      return;
    }
    this.revision.set(null);
    this.resultado.set(null);
    this.archivo.set(null);
    this.paso.set(1);
  }

  // ---------------------------------------------------------------- ayudas

  protected iconoEstado(e: EstadoFilaImportacion): string {
    return e === 'ERROR' ? '✕' : e === 'AVISO' ? '!' : '✓';
  }

  private bajar(blob: Blob, nombre: string): void {
    const a = document.createElement('a');
    a.href = URL.createObjectURL(blob);
    a.download = nombre;
    a.click();
    setTimeout(() => URL.revokeObjectURL(a.href), 1000);
  }
}
