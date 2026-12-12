import { Component, computed, inject, input, OnInit, signal, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ApiHttpService, mensajeDe } from '../../../core/api/api-http.service';
import { EmpleadoApi } from '../../../core/data/empleado.api';
import { PrivacidadApi } from '../../../core/data/privacidad.api';
import { MovilApi } from '../../../core/data/movil.api';
import { GafeteApi, GafeteEmpleado } from '../../../core/data/gafete.api';
import { AccesoPortal, ligaWhatsApp, PortalRhApi } from '../../../core/data/portal-rh.api';
import { RolRotativoApi } from '../../../core/data/rol-rotativo.api';
import { RolRotativo } from '../../../core/models/rol-rotativo.models';
import { AuthService } from '../../../core/auth/auth.service';
import { EmpresaActualService } from '../../../core/empresa/empresa-actual.service';
import { CodigoMovil, Movil } from '../../../core/models/movil.models';
import { MedioRevocacion, Revocacion } from '../../../core/models/privacidad.models';
import { JornadaApi } from '../../../core/data/jornada.api';
import { Asignacion, CodigoEnrolamiento, Empleado, Firma, RostroEstado, Turno } from '../../../core/models/empleado.models';
import { Semana, Vacaciones } from '../../../core/models/jornada.models';
import { AvisoService } from '../../../core/ui/aviso.service';
import { antiguedad, diaCorto, fechaIso, fechaNumerica, hm, hoyIso, iniciales, lunesDe, sumarDias } from '../../../core/ui/formato';
import { ConsolaIcono } from '../../consola/nucleo/consola-icono';
import { PanelLateral } from '../../../shared/panel-lateral/panel-lateral';
import { Modal } from '../../../shared/modal/modal';
import { EmpleadoForm } from '../empleado-form/empleado-form';

const DIAS = ['', 'lunes', 'martes', 'miércoles', 'jueves', 'viernes', 'sábado', 'domingo'];
const FECHA_HORA = new Intl.DateTimeFormat('es-MX', { dateStyle: 'short', timeStyle: 'short' });

type Pestana = 'RESUMEN' | 'CHECA' | 'TURNO' | 'DOCUMENTOS';

interface Requisito {
  clave: string;
  texto: string;
  listo: boolean;
  accion: string | null;
}

@Component({
  selector: 'app-empleado-ficha',
  imports: [RouterLink, Modal, EmpleadoForm, ConsolaIcono, PanelLateral],
  templateUrl: './ficha.html',
  styleUrl: './ficha.scss',
})
export class EmpleadoFicha implements OnInit {
  private readonly api = inject(EmpleadoApi);
  private readonly jornadaApi = inject(JornadaApi);
  private readonly privacidadApi = inject(PrivacidadApi);
  private readonly movilApi = inject(MovilApi);
  private readonly gafeteApi = inject(GafeteApi);
  private readonly portalApi = inject(PortalRhApi);
  private readonly empresaActual = inject(EmpresaActualService);
  private readonly auth = inject(AuthService);
  private readonly rolesApi = inject(RolRotativoApi);
  private readonly http = inject(ApiHttpService);
  private readonly avisos = inject(AvisoService);

  /** Viene de la ruta /empleados/:id. */
  readonly id = input.required<string>();

  private readonly mBaja = viewChild.required<Modal>('mBaja');
  private readonly mPin = viewChild.required<Modal>('mPin');
  private readonly mTurno = viewChild.required<Modal>('mTurno');
  private readonly mCodigo = viewChild.required<Modal>('mCodigo');
  private readonly mBorrar = viewChild.required<Modal>('mBorrar');
  private readonly mDepurar = viewChild.required<Modal>('mDepurar');
  private readonly mRevocar = viewChild.required<Modal>('mRevocar');
  private readonly mMovil = viewChild.required<Modal>('mMovil');
  private readonly mReponer = viewChild.required<Modal>('mReponer');

  /** Gafete con QR y foto de la credencial. */
  protected readonly gafete = signal<GafeteEmpleado | null>(null);
  /** Por qué no se pudo leer el gafete (se muestra en la tarjeta en vez de esconderla). */
  protected readonly gafeteError = signal<string | null>(null);
  /** Checada móvil: permiso y celular personal vinculado. */
  protected readonly movil = signal<Movil | null>(null);
  protected readonly portal = signal<AccesoPortal | null>(null);
  // Lo que puede hacer quien ve la ficha (el administrador, todo).
  protected readonly esRh = computed(() => this.auth.esRh());
  protected readonly edita = computed(() => this.auth.puede('EMPLEADOS_EDITAR'));
  protected readonly bio = computed(() => this.auth.puede('EMPLEADOS_BIOMETRIA'));
  protected readonly portalP = computed(() => this.auth.puede('EMPLEADOS_PORTAL'));
  protected readonly turnoP = computed(() => this.auth.puede('TURNOS_ASIGNAR'));
  protected readonly reporta = computed(() => this.auth.puede('REPORTES_VER'));
  /** Liga recién generada: se muestra para copiarla o mandarla otra vez. */
  protected readonly ligaPortal = signal<{ liga: string; whatsapp: string; expira: string } | null>(null);
  protected readonly codigoMovilVista = signal<CodigoMovil | null>(null);

  /** Revocaciones del consentimiento biométrico (LFPDPPP). */
  protected readonly revocaciones = signal<Revocacion[]>([]);
  protected readonly revFecha = signal(hoyIso());
  protected readonly revMedio = signal<MedioRevocacion>('ESCRITO');
  protected readonly revNota = signal('');
  protected readonly MEDIOS: { v: MedioRevocacion; t: string }[] = [
    { v: 'ESCRITO', t: 'Por escrito' },
    { v: 'CORREO', t: 'Por correo' },
    { v: 'VERBAL', t: 'De palabra' },
    { v: 'OTRO', t: 'Otro medio' },
  ];
  protected readonly descargandoExpediente = signal(false);

  protected readonly empleado = signal<Empleado | null>(null);
  protected readonly historial = signal<Asignacion[]>([]);
  protected readonly turnos = signal<Turno[]>([]);
  protected readonly rostro = signal<RostroEstado | null>(null);
  protected readonly firma = signal<Firma | null>(null);
  protected readonly vacaciones = signal<Vacaciones | null>(null);
  protected readonly semana = signal<Semana | null>(null);
  protected readonly codigo = signal<CodigoEnrolamiento | null>(null);
  protected readonly cargando = signal(true);
  protected readonly enviando = signal(false);
  protected readonly editando = signal(false);

  // Campos de las ventanas
  protected readonly bajaFecha = signal(hoyIso());
  protected readonly bajaMotivo = signal('');
  protected readonly pin = signal('');
  protected readonly turnoId = signal(0);
  // Rol rotativo (alternativa al turno fijo).
  protected readonly roles = signal<RolRotativo[]>([]);
  protected readonly rolesActivos = computed(() => this.roles().filter((r) => r.activo));
  protected readonly modoTurno = signal<'FIJO' | 'ROL'>('FIJO');
  protected readonly rolId = signal(0);
  protected readonly grupoId = signal(0);
  protected readonly gruposDelRol = computed(() =>
    (this.roles().find((r) => r.rolId === this.rolId())?.grupos ?? []).filter((g) => g.activo),
  );
  protected readonly turnoDesde = signal(hoyIso());
  protected readonly turnoHasta = signal('');
  protected readonly borrarMotivo = signal('');

  protected readonly iniciales = computed(() => iniciales(this.empleado()?.nombreCompleto));

  protected readonly pestana = signal<Pestana>('RESUMEN');
  protected readonly masAbierto = signal(false);

  protected readonly antiguedad = computed(() => {
    const e = this.empleado();
    return e?.activo ? antiguedad(e.fechaIngreso) : '';
  });

  protected readonly lineaPuesto = computed(() => {
    const e = this.empleado();
    if (!e) {
      return '';
    }
    return [[e.area, e.puesto].filter(Boolean).join(' · '), e.sucursal, e.jefe ? `jefe: ${e.jefe}` : null].filter(Boolean).join(' · ');
  });

  /** Lo que necesita para poder checar (turno, rostro si checa con rostro, PIN y acuerdo firmado). */
  protected readonly requisitos = computed<Requisito[]>(() => {
    const e = this.empleado();
    if (!e || !e.activo) {
      return [];
    }
    const lista: Requisito[] = [
      { clave: 'turno', texto: this.turnoActual() ? 'Turno asignado' : 'Sin turno asignado', listo: !!this.turnoActual(), accion: 'Asignar' },
    ];
    if (e.metodoChecada === 'FACIAL') {
      const conRostro = !!this.rostroTexto();
      lista.push({ clave: 'rostro', texto: conRostro ? 'Rostro registrado' : 'Rostro sin registrar', listo: conRostro, accion: 'Código' });
    }
    lista.push({ clave: 'pin', texto: e.tienePin ? 'PIN asignado' : 'Sin PIN', listo: e.tienePin, accion: 'Asignar' });
    const firmado = !!this.firma()?.firmado;
    lista.push({ clave: 'acuerdo', texto: firmado ? 'Acuerdo firmado' : 'Acuerdo sin firmar', listo: firmado, accion: null });
    return lista;
  });

  protected readonly listos = computed(() => this.requisitos().filter((r) => r.listo).length);

  /** Los 7 días de la semana actual con color, como en Jornadas. */
  protected readonly diasSemana = computed(() => {
    const s = this.semana();
    const lunes = lunesDe(hoyIso());
    const hoy = hoyIso();
    const porFecha = new Map((s?.dias ?? []).map((d) => [d.fecha, d]));
    return [0, 1, 2, 3, 4, 5, 6].map((k) => {
      const f = sumarDias(lunes, k);
      const d = porFecha.get(f);
      let clase = 'vacia';
      let valor = '';
      if (d) {
        switch (d.estado) {
          case 'DESCANSO':
          case 'FESTIVO':
            clase = 'descanso';
            break;
          case 'INCIDENCIA':
            clase = 'info';
            valor = (d.incidencia ?? 'Inc.').split(/\s+/)[0].slice(0, 6);
            break;
          case 'FALTA':
          case 'SIN_SALIDA':
            clase = 'error';
            valor = d.estado === 'FALTA' ? 'falta' : 'sin salida';
            break;
          case 'PENDIENTE':
            clase = 'hoy';
            valor = '—';
            break;
          default:
            valor = hm(d.minutosTrabajados);
            clase = d.estado === 'EN_CURSO' ? (d.minutosRetardo > 0 ? 'aviso' : 'hoy') : d.minutosExtra > 0 || d.minutosRetardo > 0 ? 'aviso' : 'ok';
        }
      }
      return { fecha: f, dia: diaCorto(f), valor, clase, esHoy: f === hoy };
    });
  });

  protected readonly vacacionesBarra = computed(() => {
    const v = this.vacaciones();
    if (!v) {
      return null;
    }
    const total = Math.max(1, v.ganados + v.ajustes);
    return { total: v.ganados + v.ajustes, usadoPct: Math.min(100, Math.round(((v.tomados + v.enTramite) / total) * 100)) };
  });

  protected readonly subtitulo = computed(() => {
    const e = this.empleado();
    return e ? ['No. ' + e.numeroEmpleado, e.area, e.puesto, e.sucursal].filter(Boolean).join(' · ') : '';
  });

  protected readonly datos = computed(() => {
    const e = this.empleado();
    if (!e) {
      return [];
    }
    return [
      { k: 'Ingreso', v: fechaNumerica(e.fechaIngreso) },
      ...(e.fechaBaja ? [{ k: 'Baja', v: fechaNumerica(e.fechaBaja) }] : []),
      { k: 'Sucursal', v: e.sucursal },
      { k: 'Área · puesto', v: [e.area, e.puesto].filter(Boolean).join(' · ') || '—' },
      { k: 'Jefe directo', v: e.jefe ?? '—' },
      { k: 'Correo', v: e.correo ?? '—' },
      { k: 'Teléfono', v: e.telefono ?? '—' },
      ...(e.razonSocial ? [{ k: 'Razón social', v: e.razonSocial + (e.rfcPatron ? ' · ' + e.rfcPatron : '') }] : []),
      ...(e.registroPatronal
        ? [{ k: 'Registro patronal', v: e.registroPatronal + (e.registroPatronalId ? ' (propio)' : ' (de su sucursal)') }]
        : []),
      { k: 'NSS', v: e.nss ?? '—' },
      { k: 'CURP', v: e.curp ?? '—' },
      { k: 'RFC', v: e.rfc ?? '—' },
    ];
  });

  protected readonly turnoActual = computed(() => {
    const a = this.historial().find((x) => x.vigenteHoy);
    if (!a) {
      return null;
    }
    const t = this.turnos().find((x) => x.turnoId === a.turnoId);
    return { a, t, detalle: t ? describirTurno(t) : '' };
  });

  /** Hoy en la zona de la empresa, como 'AAAA-MM-DD' (se compara con las fechas de vigencia tal cual). */
  private hoyMx(): string {
    return new Date().toLocaleDateString('en-CA', { timeZone: 'America/Mexico_City' });
  }

  private filaHistorial(x: { rolGrupoId?: number | null; rol?: string | null; grupo?: string | null; turno?: string | null; vigenteDesde: string; vigenteHasta?: string | null }) {
    return {
      turno: x.rolGrupoId ? `Rol ${x.rol} · Grupo ${x.grupo}` : x.turno,
      periodo: `${fechaNumerica(x.vigenteDesde)} al ${x.vigenteHasta ? fechaNumerica(x.vigenteHasta) : 'sin fin'}`,
    };
  }

  /** Asignaciones que empiezan después de hoy, la más próxima primero. */
  protected readonly turnosProximos = computed(() => {
    const hoy = this.hoyMx();
    return this.historial()
      .filter((x) => !x.vigenteHoy && x.vigenteDesde > hoy)
      .sort((a, b) => a.vigenteDesde.localeCompare(b.vigenteDesde))
      .map((x) => this.filaHistorial(x));
  });

  /** Asignaciones que ya terminaron, la más reciente primero. */
  protected readonly turnosAnteriores = computed(() => {
    const hoy = this.hoyMx();
    return this.historial()
      .filter((x) => !x.vigenteHoy && x.vigenteDesde <= hoy)
      .sort((a, b) => b.vigenteDesde.localeCompare(a.vigenteDesde))
      .map((x) => this.filaHistorial(x));
  });

  protected readonly rostroTexto = computed(() => {
    const r = this.rostro();
    if (!r || r.plantillas === 0) {
      return null;
    }
    return `${r.plantillas} plantillas · ${r.modelo ?? ''} · alta el ${r.ultimaAlta ? FECHA_HORA.format(new Date(r.ultimaAlta)) : '—'}`;
  });

  protected readonly firmaTexto = computed(() => {
    const f = this.firma();
    if (!f?.firmado) {
      return null;
    }
    const metodo = f.metodoElegido === 'FACIAL'
      ? (f.consentimientoBiometrico ? 'eligió rostro con consentimiento biométrico expreso' : 'eligió rostro')
      : 'eligió PIN, sin biometría';
    const huella = f.hashFirma ? ` · huella de firma ${f.hashFirma.slice(0, 4)}…${f.hashFirma.slice(-4)}` : '';
    return { fecha: f.firmadoEn ? FECHA_HORA.format(new Date(f.firmadoEn)) : '', detalle: metodo + huella };
  });

  protected readonly semanaVista = computed(() => {
    const s = this.semana();
    if (!s) {
      return [];
    }
    return [
      { k: 'Horas trabajadas', v: hm(s.minutosTrabajados), clase: '' },
      { k: `Extra (de ${Number(s.limites.extraMaxSemanal)} h)`, v: `${hm(s.minutosExtra)} · ${s.porcentajeTopeExtra} %`, clase: s.porcentajeTopeExtra >= 80 ? 'aviso' : '' },
      { k: 'Retardos', v: String(s.retardos), clase: s.retardos > 0 ? 'aviso' : '' },
      { k: 'Faltas', v: String(s.faltas), clase: s.faltas > 0 ? 'error' : '' },
    ];
  });

  protected readonly fechaNumerica = fechaNumerica;

  ngOnInit(): void {
    void this.cargar();
  }

  // ---------------- Editar ----------------

  protected abrirEditar(): void {
    this.masAbierto.set(false);
    this.editando.set(true);
  }

  protected alGuardarEdicion(e: Empleado): void {
    this.empleado.set(e);
    this.editando.set(false);
  }

  protected cerrarEditar(): void {
    this.editando.set(false);
  }

  /** Acción de la casilla de "Lista para checar". */
  protected resolver(r: Requisito): void {
    if (r.clave === 'turno') {
      this.abrirTurno();
    } else if (r.clave === 'rostro') {
      void this.generarCodigo();
    } else if (r.clave === 'pin') {
      this.abrirPin();
    }
  }

  // ---------------- Baja y reactivar ----------------

  protected abrirBaja(): void {
    this.masAbierto.set(false);
    this.bajaFecha.set(hoyIso());
    this.bajaMotivo.set('');
    this.mBaja().abrir();
  }

  protected async darDeBaja(): Promise<void> {
    await this.accion(async () => {
      const r = await this.api.baja(this.idNum(), this.bajaFecha(), this.bajaMotivo().trim() || null);
      this.empleado.set(r.data!);
      this.mBaja().cerrar();
      void this.cargar(); // el rostro se borró: refresca la tarjeta de checado
      return mensajeDe(r);
    });
  }

  /** Todo lo de la persona desde su ingreso, en un PDF (para una baja, inspección o juicio). */
  protected async descargarExpediente(): Promise<void> {
    const e = this.empleado();
    if (!e) {
      return;
    }
    this.masAbierto.set(false);
    this.descargandoExpediente.set(true);
    try {
      await this.http.descargar('/api/reportes/expediente', { empleadoId: e.empleadoId },
        `expediente-jornada_${e.numeroEmpleado}.pdf`);
    } catch (err) {
      this.avisos.error(err);
    } finally {
      this.descargandoExpediente.set(false);
    }
  }

  protected abrirDepurar(): void {
    this.mDepurar().abrir();
  }

  protected async depurarFotos(): Promise<void> {
    await this.accion(async () => {
      const r = await this.api.depurarFotos(this.idNum());
      this.empleado.set(r.data!);
      this.mDepurar().cerrar();
      return mensajeDe(r);
    });
  }

  protected async reactivar(): Promise<void> {
    this.masAbierto.set(false);
    await this.accion(async () => {
      const r = await this.api.reactivar(this.idNum());
      this.empleado.set(r.data!);
      return mensajeDe(r);
    });
  }

  // ---------------- PIN ----------------

  protected abrirPin(): void {
    this.pin.set('');
    this.mPin().abrir();
  }

  protected async guardarPin(): Promise<void> {
    if (!/^[0-9]{4,6}$/.test(this.pin())) {
      this.avisos.info('El PIN debe tener de 4 a 6 dígitos.');
      return;
    }
    await this.accion(async () => {
      const r = await this.api.cambiarPin(this.idNum(), this.pin());
      this.mPin().cerrar();
      this.empleado.set(await this.api.obtener(this.idNum()));
      return mensajeDe(r);
    });
  }

  // ---------------- Turno ----------------

  protected abrirTurno(): void {
    const a = this.turnoActual()?.a;
    this.modoTurno.set(a?.rolGrupoId ? 'ROL' : 'FIJO');
    this.rolId.set(a?.rolId ?? 0);
    this.grupoId.set(a?.rolGrupoId ?? 0);
    if (this.turnoP() && this.roles().length === 0) {
      void this.rolesApi.listar().then((l) => this.roles.set(l)).catch(() => undefined);
    }
    this.turnoId.set(this.turnoActual()?.a.turnoId ?? 0);
    this.turnoDesde.set(hoyIso());
    this.turnoHasta.set('');
    this.mTurno().abrir();
  }

  protected elegirTurno(e: Event): void {
    this.turnoId.set(Number((e.target as HTMLSelectElement).value));
  }

  protected elegirRol(e: Event): void {
    this.rolId.set(Number((e.target as HTMLSelectElement).value));
    this.grupoId.set(0);
  }

  protected elegirGrupo(e: Event): void {
    this.grupoId.set(Number((e.target as HTMLSelectElement).value));
  }

  protected async asignarTurno(): Promise<void> {
    const rol = this.modoTurno() === 'ROL';
    if (rol ? !this.grupoId() : !this.turnoId()) {
      this.avisos.info(rol ? 'Elige el rol y el grupo.' : 'Elige el turno.');
      return;
    }
    await this.accion(async () => {
      const hasta = this.turnoHasta() || null;
      const r = rol
        ? await this.api.asignarRol(this.idNum(), this.grupoId(), this.turnoDesde(), hasta)
        : await this.api.asignarTurno(this.idNum(), this.turnoId(), this.turnoDesde(), hasta);
      this.mTurno().cerrar();
      this.historial.set(await this.api.historialTurnos(this.idNum()));
      return mensajeDe(r, 'Turno asignado.');
    });
  }

  // ---------------- Rostro ----------------

  protected async generarCodigo(): Promise<void> {
    await this.accion(async () => {
      const r = await this.api.codigoRostro(this.idNum());
      this.codigo.set(r.data!);
      this.mCodigo().abrir();
      return mensajeDe(r, 'Código generado.');
    });
  }

  // ---------------- Checada móvil ----------------

  protected async cambiarPermisoMovil(ev: Event): Promise<void> {
    const input = ev.target as HTMLInputElement;
    const permitido = input.checked;
    const m = this.movil();
    if (!permitido && m?.vinculado
      && !confirm('Su celular quedará desvinculado y ya no podrá checar desde él. ¿Continuar?')) {
      input.checked = true;
      return;
    }
    await this.accion(async () => {
      try {
        const r = await this.movilApi.permiso(this.idNum(), permitido);
        this.movil.set(r.data!);
        return mensajeDe(r, 'Listo.');
      } catch (e) {
        input.checked = !permitido;
        throw e;
      }
    });
  }

  protected async codigoMovil(): Promise<void> {
    await this.accion(async () => {
      const r = await this.movilApi.codigo(this.idNum());
      this.codigoMovilVista.set(r.data!);
      this.movil.set(r.data!.movil);
      this.mMovil().abrir();
      return mensajeDe(r, 'Código generado.');
    });
  }

  protected async desvincularMovil(): Promise<void> {
    if (!confirm('Su celular dejará de poder checar. Para volver a usarlo, genera un código nuevo. ¿Desvincular?')) {
      return;
    }
    await this.accion(async () => {
      const r = await this.movilApi.desvincular(this.idNum());
      this.movil.set(r.data!);
      return mensajeDe(r, 'Celular desvinculado.');
    });
  }

  // ---------------- Portal del empleado ----------------

  /** Genera una liga de un solo uso y abre WhatsApp con el mensaje listo. */
  protected async invitarPortal(): Promise<void> {
    const ventana = window.open('', '_blank');
    await this.accion(async () => {
      try {
        const r = await this.portalApi.invitar(this.idNum());
        const inv = r.data!;
        const whatsapp = ligaWhatsApp(inv, this.empresaActual.empresa()?.nombre ?? 'tu empresa');
        this.ligaPortal.set({ liga: inv.liga, whatsapp, expira: inv.expira });
        this.portal.set(await this.portalApi.acceso(this.idNum()).catch(() => this.portal()));
        if (ventana) {
          ventana.location.href = whatsapp;
        }
        return mensajeDe(r, 'Invitación lista.');
      } catch (e) {
        ventana?.close();
        throw e;
      }
    });
  }

  protected async copiarLigaPortal(): Promise<void> {
    const l = this.ligaPortal();
    if (!l) {
      return;
    }
    try {
      await navigator.clipboard.writeText(l.liga);
      this.avisos.ok('Liga copiada.');
    } catch {
      this.avisos.error(new Error('No se pudo copiar. Selecciona la liga y cópiala a mano.'));
    }
  }

  protected async quitarPortal(): Promise<void> {
    if (!confirm('Ya no podrá entrar a su portal ni pedir permisos desde ahí. Lo que ya pidió se conserva. ¿Quitar acceso?')) {
      return;
    }
    await this.accion(async () => {
      const r = await this.portalApi.quitar(this.idNum());
      this.ligaPortal.set(null);
      this.portal.set(await this.portalApi.acceso(this.idNum()).catch(() => null));
      return mensajeDe(r, 'Acceso quitado.');
    });
  }

  protected fechaHora(iso: string | null): string {
    return iso ? FECHA_HORA.format(new Date(iso)) : '—';
  }

  protected hora(iso: string): string {
    return new Date(iso).toLocaleTimeString('es-MX', { hour: '2-digit', minute: '2-digit' });
  }

  protected horaExpira(c: CodigoEnrolamiento): string {
    return new Date(c.expira).toLocaleTimeString('es-MX', { hour: '2-digit', minute: '2-digit' });
  }

  protected abrirBorrar(): void {
    this.borrarMotivo.set('');
    this.mBorrar().abrir();
  }

  protected async borrarRostro(): Promise<void> {
    if (this.borrarMotivo().trim().length < 5) {
      this.avisos.info('Escribe el motivo (al menos 5 caracteres).');
      return;
    }
    await this.accion(async () => {
      const r = await this.api.borrarRostro(this.idNum(), this.borrarMotivo().trim());
      this.rostro.set(r.data!);
      this.mBorrar().cerrar();
      this.empleado.set(await this.api.obtener(this.idNum()));
      return mensajeDe(r, 'Rostro borrado.');
    });
  }

  // ---------------- Revocación del consentimiento ----------------

  protected abrirRevocar(): void {
    this.revFecha.set(hoyIso());
    this.revMedio.set('ESCRITO');
    this.revNota.set('');
    this.mRevocar().abrir();
  }

  protected async revocar(): Promise<void> {
    await this.accion(async () => {
      const r = await this.privacidadApi.revocar({
        empleadoId: this.idNum(),
        fechaSolicitud: this.revFecha(),
        medio: this.revMedio(),
        nota: this.revNota().trim() || null,
      });
      this.mRevocar().cerrar();
      await this.cargar();
      return mensajeDe(r, 'Revocación registrada.');
    });
  }

  protected readonly hoy = hoyIso();
  protected readonly e_tienePin = computed(() => this.empleado()?.tienePin ?? false);

  protected medioTexto(m: MedioRevocacion): string {
    return this.MEDIOS.find((x) => x.v === m)?.t ?? m;
  }

  protected leerMedio(e: Event): MedioRevocacion {
    return (e.target as HTMLSelectElement).value as MedioRevocacion;
  }

  // ---------------- Registro de jornada ----------------

  protected async descargarRegistro(): Promise<void> {
    this.masAbierto.set(false);
    const hoy = new Date();
    const desde = fechaIso(new Date(hoy.getFullYear(), hoy.getMonth(), 1));
    await this.accion(async () => {
      await this.http.descargar('/api/reportes/registro-jornada', { empleadoId: this.idNum(), desde, hasta: hoyIso() }, 'registro-jornada.pdf');
      return 'Registro de jornada del mes descargado.';
    });
  }

  protected leerValor(e: Event): string {
    return (e.target as HTMLInputElement).value;
  }

  // ---------------- Carga ----------------

  private idNum(): number {
    return Number(this.id());
  }

  private async cargar(): Promise<void> {
    this.cargando.set(true);
    const id = this.idNum();
    try {
      const [e, historial, turnos, rostro, firmas, vac, semana] = await Promise.all([
        this.api.obtener(id),
        this.api.historialTurnos(id),
        this.api.turnos(),
        this.bio() ? this.api.rostro(id).catch(() => null) : Promise.resolve(null),
        this.esRh() ? this.api.firmas().catch(() => []) : Promise.resolve([]),
        this.jornadaApi.vacaciones(id).catch(() => null),
        this.jornadaApi.semana(lunesDe(hoyIso()), id).catch(() => []),
      ]);
      this.revocaciones.set(this.esRh() ? await this.privacidadApi.revocaciones(id).catch(() => []) : []);
      this.movil.set(this.bio() ? await this.movilApi.estado(id).catch(() => null) : null);
      this.portal.set(this.portalP() ? await this.portalApi.acceso(id).catch(() => null) : null);
      this.gafete.set(null);
      this.gafeteError.set(null);
      if (this.edita()) {
        try {
          this.gafete.set(await this.gafeteApi.estado(id));
        } catch (err) {
          const status = (err as { status?: number })?.status;
          this.gafeteError.set(status === 404
            ? 'El servidor todavía no tiene gafetes. Actualiza y reinicia la API (migración V31).'
            : 'No se pudo cargar la credencial' + (status ? ` (error ${status})` : '') + '. Vuelve a abrir la ficha.');
        }
      }
      this.empleado.set(e);
      this.historial.set(historial);
      this.turnos.set(turnos.filter((t) => t.activo));
      this.rostro.set(rostro);
      this.firma.set(firmas.find((f) => f.empleadoId === id) ?? null);
      this.vacaciones.set(vac);
      this.semana.set(semana[0] ?? null);
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.cargando.set(false);
    }
  }

  // --- Credencial con QR ---
  /** El gafete trae fecha y hora; en la ficha basta el día (en la hora local). */
  protected desdeGafete(instante: string): string {
    return fechaNumerica(fechaIso(new Date(instante)));
  }

  protected descargarCredencial(): Promise<void> {
    return this.accion(async () => {
      await this.gafeteApi.credencial(this.idNum());
      this.gafete.set(await this.gafeteApi.estado(this.idNum()));
      return 'Credencial descargada. Imprímela al 100 % (tamaño real) para que el QR se lea bien.';
    });
  }

  protected fotoDeChecada(): Promise<void> {
    return this.accion(async () => {
      const r = await this.gafeteApi.fotoDesdeChecada(this.idNum());
      this.gafete.set(r.data!);
      return mensajeDe(r, 'Foto tomada.');
    });
  }

  protected async subirFoto(ev: Event): Promise<void> {
    const campo = ev.target as HTMLInputElement;
    const archivo = campo.files?.[0];
    campo.value = '';
    if (!archivo) {
      return;
    }
    await this.accion(async () => {
      const r = await this.gafeteApi.subirFoto(this.idNum(), await fotoCredencial(archivo));
      this.gafete.set(r.data!);
      return mensajeDe(r, 'Foto guardada.');
    });
  }

  protected quitarFoto(): Promise<void> {
    return this.accion(async () => {
      const r = await this.gafeteApi.quitarFoto(this.idNum());
      this.gafete.set(r.data!);
      return mensajeDe(r, 'Foto quitada.');
    });
  }

  protected async reponerGafete(): Promise<void> {
    await this.accion(async () => {
      const r = await this.gafeteApi.reponer(this.idNum());
      this.gafete.set(r.data!);
      this.mReponer().cerrar();
      return mensajeDe(r, 'Gafete repuesto.');
    });
  }

  private async accion(fn: () => Promise<string>): Promise<void> {
    this.enviando.set(true);
    try {
      this.avisos.ok(await fn());
    } catch (e) {
      this.avisos.error(e);
    } finally {
      this.enviando.set(false);
    }
  }
}

/** "Comida 60 min · tolerancia 10 min · descanso sábado y domingo · 40 h/semana". */
function describirTurno(t: Turno): string {
  const descanso = [1, 2, 3, 4, 5, 6, 7].filter((d) => !t.diasLaborables.includes(d)).map((d) => DIAS[d]);
  const textoDescanso = descanso.length === 0 ? 'sin descanso' : `descanso ${descanso.join(' y ')}`;
  return `Comida ${t.comidaMin} min · tolerancia ${t.toleranciaMin} min · ${textoDescanso} · ${Number(t.horasSemana)} h/semana`;
}

/**
 * Recorta al centro en 4:5 (proporción de la foto de la credencial) y la baja a 480×600 en JPEG,
 * así cualquier foto del celular pesa menos de 200 KB.
 */
async function fotoCredencial(archivo: File): Promise<Blob> {
  const img = await createImageBitmap(archivo).catch(() => {
    throw new Error('No se pudo abrir la imagen. Usa una foto JPG o PNG.');
  });
  const proporcion = 4 / 5;
  let w = img.width;
  let h = img.height;
  if (w / h > proporcion) {
    w = h * proporcion;
  } else {
    h = w / proporcion;
  }
  const lienzo = document.createElement('canvas');
  lienzo.width = 480;
  lienzo.height = 600;
  lienzo.getContext('2d')!.drawImage(img, (img.width - w) / 2, (img.height - h) / 2, w, h, 0, 0, 480, 600);
  img.close();
  return new Promise((ok, mal) => lienzo.toBlob((b) => (b ? ok(b) : mal(new Error('No se pudo preparar la foto.'))), 'image/jpeg', 0.85));
}
