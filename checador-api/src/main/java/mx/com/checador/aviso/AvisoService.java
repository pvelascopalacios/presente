package mx.com.checador.aviso;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mx.com.checador.aviso.AvisoDtos.*;
import mx.com.checador.aviso.Correo.Fila;
import mx.com.checador.aviso.Correo.Numero;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.seguridad.Permiso;
import mx.com.checador.domain.seguridad.Rol;
import mx.com.checador.jornada.PanelService;
import mx.com.checador.jornada.dto.EnVivoDto;
import mx.com.checador.jornada.dto.EnVivoEmpleadoDto;
import mx.com.checador.kiosco.ZonaHorariaService;
import mx.com.checador.security.AccesoUsuario;
import mx.com.checador.security.AccesoUsuarioRepository;
import mx.com.checador.security.AlcanceService;
import mx.com.checador.security.CurrentUser;
import mx.com.checador.security.CurrentUserService;
import mx.com.checador.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Avisos por correo de los usuarios del panel: qué recibe cada quien, y armar los correos que tocan.
 * Cada correo respeta los permisos y el alcance del usuario: un jefe de área solo ve a su gente.
 * El envío lo hace {@link AvisosJob}; aquí solo se arma y se marca lo enviado.
 */
@Slf4j
@Service
@Transactional
@RequiredArgsConstructor
public class AvisoService {

    public static final String RESUMEN_DIA = "RESUMEN_DIA";
    public static final String EXTRA = "EXTRA";
    public static final String SOLICITUDES = "SOLICITUDES";
    public static final String SEMANAL = "SEMANAL";
    public static final String EQUIPOS = "EQUIPOS";
    private static final Set<Integer> MINUTOS_EQUIPOS = Set.of(15, 30, 60, 120);
    /** El horario en que se avisa empieza esto antes de la primera entrada del día. */
    private static final Duration ANTES_DE_ENTRADA = Duration.ofMinutes(30);
    /** Tiempo extra a partir del cual se avisa que alguien sigue después de su turno. */
    private static final int MINUTOS_QUEDANDOSE = 30;

    private static final Locale ES = Locale.forLanguageTag("es-MX");
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("H:mm");
    private static final DateTimeFormatter DIA_LARGO = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", ES);
    private static final DateTimeFormatter DIA_CORTO = DateTimeFormatter.ofPattern("d MMM", ES);
    private static final List<String> TIPOS_EXTRA = List.of("EXTRA_SEMANAL_EXCEDIDA", "EXTRA_FUERA_DE_LEY",
            "DIAS_EXTRA_EXCEDIDOS", "EXTRA_DIARIA_EXCEDIDA", "JORNADA_DIARIA_EXCEDIDA");
    private static final Duration ENTRE_LOTES = Duration.ofMinutes(55);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate jdbc;
    private final AlcanceService alcance;
    private final AccesoUsuarioRepository accesos;
    private final CurrentUserService currentUser;
    private final PanelService panel;
    private final ZonaHorariaService zonas;
    private final AvisosProperties props;
    private final CorreoSender sender;
    private final mx.com.checador.horario.TurnoDelDiaService turnoDelDia;

    // ================================================================ lo que configura cada usuario

    @Transactional(readOnly = true)
    public MisAvisosDto mios() {
        CurrentUser yo = yo();
        Usuario u = usuario(yo.usuarioId());
        Set<Permiso> p = permisos(u);
        Pref pref = pref(u.id()).orElse(Pref.NINGUNA);
        Empresa emp = empresa();
        return new MisAvisosDto(u.correo(), alcanceTexto(u),
                new OpcionDto(p.contains(Permiso.CHECADAS_VER), pref.resumenDia() && p.contains(Permiso.CHECADAS_VER)),
                pref.hora(), pref.dias(),
                new OpcionDto(p.contains(Permiso.CHECADAS_VER), pref.extra() && p.contains(Permiso.CHECADAS_VER)),
                new OpcionDto(puedeSolicitudes(p), pref.solicitudes() && puedeSolicitudes(p)),
                new OpcionDto(p.contains(Permiso.ANALITICA), pref.semanal() && p.contains(Permiso.ANALITICA)),
                remitente(emp) + " <" + props.remitente() + ">",
                new OpcionDto(puedeEquipos(p), pref.equiposActivo(u.rol()) && puedeEquipos(p)),
                pref.equiposMin());
    }

    public MisAvisosDto guardar(MisAvisosRequest r) {
        CurrentUser yo = yo();
        Usuario u = usuario(yo.usuarioId());
        Set<Permiso> p = permisos(u);
        boolean dia = r.resumenDia() && p.contains(Permiso.CHECADAS_VER);
        boolean extra = r.extra() && p.contains(Permiso.CHECADAS_VER);
        boolean sol = r.solicitudes() && puedeSolicitudes(p);
        boolean sem = r.semanal() && p.contains(Permiso.ANALITICA);
        if (r.equiposMinutos() != null && !MINUTOS_EQUIPOS.contains(r.equiposMinutos())) {
            throw BusinessException.badRequest("Elige 15, 30, 60 o 120 minutos.");
        }
        Optional<Pref> antes = pref(u.id());
        if (antes.isEmpty()) {
            jdbc.update("""
                    INSERT INTO aviso_preferencia (empresa_id, usuario_id, resumen_dia, resumen_hora, resumen_dias,
                                                   extra, solicitudes, semanal, token_baja)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, TenantContext.require(), u.id(), dia, r.resumenHora(), r.resumenDias(), extra, sol, sem,
                    token());
        } else {
            Pref a = antes.get();
            // Al volver a encender extra o solicitudes no se manda lo acumulado mientras estuvo apagado.
            boolean reinicia = (extra && !a.extra()) || (sol && !a.solicitudes());
            jdbc.update("""
                    UPDATE aviso_preferencia
                       SET resumen_dia = ?, resumen_hora = ?, resumen_dias = ?, extra = ?, solicitudes = ?, semanal = ?,
                           activado_en = CASE WHEN ? THEN now() ELSE activado_en END, actualizado_en = now()
                     WHERE usuario_id = ?
                    """, dia, r.resumenHora(), r.resumenDias(), extra, sol, sem, reinicia, u.id());
        }
        // Equipos: null = sin cambio. Si coincide con lo de su rol se guarda tal cual (ya no sigue al rol).
        if (r.equipos() != null || r.equiposMinutos() != null) {
            jdbc.update("""
                    UPDATE aviso_preferencia
                       SET equipos = coalesce(?, equipos), equipos_minutos = coalesce(?, equipos_minutos),
                           actualizado_en = now()
                     WHERE usuario_id = ?
                    """, r.equipos() == null ? null : r.equipos() && puedeEquipos(p),
                    r.equiposMinutos() == null ? null : r.equiposMinutos().shortValue(), u.id());
        }
        return mios();
    }

    /** Manda ahora mismo el resumen del día al usuario, aunque no haya nada que reportar. */
    public String prueba() {
        CurrentUser yo = yo();
        Usuario u = usuario(yo.usuarioId());
        if (!permisos(u).contains(Permiso.CHECADAS_VER)) {
            throw BusinessException.forbidden("Para la prueba necesitas permiso de ver checadas.");
        }
        Empresa emp = empresa();
        Pref pref = pref(u.id()).orElseGet(() -> {
            String t = token();
            jdbc.update("INSERT INTO aviso_preferencia (empresa_id, usuario_id, token_baja) VALUES (?, ?, ?)",
                    TenantContext.require(), u.id(), t);
            return Pref.NINGUNA.conToken(t);
        });
        ZonedDateTime ahora = ZonedDateTime.now(zonas.deEmpresa(emp.id()));
        Mensaje m = resumenDia(emp, u, pref, alcance.deUsuario(u.id(), u.rol()), panel.enVivo(null),
                sucursales(), ahora.toLocalDate(), true);
        try {
            sender.enviar(m);
        } catch (MailException ex) {
            throw BusinessException.unprocessable(
                    "No se pudo enviar el correo. Revisa que el servidor de correo esté encendido (MAIL_HOST y MAIL_PORT).");
        }
        return u.correo();
    }

    @Transactional(readOnly = true)
    public CorreoEmpresaDto correoEmpresa() {
        Empresa e = empresa();
        return new CorreoEmpresaDto(e.remitenteNombre(), e.responderA(), e.nombre() + " · Presente", props.remitente());
    }

    public CorreoEmpresaDto guardarCorreoEmpresa(CorreoEmpresaRequest r) {
        jdbc.update("UPDATE empresa SET correo_remitente_nombre = ?, correo_responder_a = ? WHERE empresa_id = ?",
                limpio(r.remitenteNombre()), limpio(r.responderA()), TenantContext.require());
        return correoEmpresa();
    }

    // ================================================================ lo que arma la tarea programada

    /** Los correos que tocan ahora en la empresa fijada. No manda nada: eso lo hace el job. */
    public List<Mensaje> pendientes(Instant instante) {
        Empresa emp = empresa();
        if (!emp.activa()) {
            return List.of();
        }
        ZonedDateTime ahora = instante.atZone(zonas.deEmpresa(emp.id()));
        LocalDate hoy = ahora.toLocalDate();
        List<Mensaje> out = new ArrayList<>();
        EnVivoDto vivo = null;
        Map<Long, String> sucursales = null;
        Equipos equipos = null;

        for (Object[] fila : suscritos()) {
            Usuario u = (Usuario) fila[0];
            Pref pref = (Pref) fila[1];
            Set<Permiso> p = permisos(u);
            Optional<Set<Long>> ver = alcance.deUsuario(u.id(), u.rol());
            if (sucursales == null) {
                sucursales = sucursales();
            }

            if (pref.resumenDia() && p.contains(Permiso.CHECADAS_VER) && tocaResumen(ahora, pref)
                    && !enviado(u.id(), "DIA:" + hoy)) {
                if (vivo == null) {
                    vivo = panel.enVivo(null);
                }
                out.add(resumenDia(emp, u, pref, ver, vivo, sucursales, hoy, false));
            }
            if (pref.extra() && p.contains(Permiso.CHECADAS_VER)) {
                Mensaje m = extra(emp, u, pref, ver, sucursales);
                if (m != null) {
                    out.add(m);
                }
            }
            // Aprobación de extra: quien sigue en la sucursal más de 30 min después de su turno (el mismo día).
            if (pref.extra() && p.contains(Permiso.CHECADAS_APROBAR) && requiereAprobacionExtra()) {
                if (vivo == null) {
                    vivo = panel.enVivo(null);
                }
                Mensaje m = quedandose(emp, u, pref, ver, vivo, sucursales, hoy);
                if (m != null) {
                    out.add(m);
                }
            }
            if (pref.solicitudes() && puedeSolicitudes(p)) {
                Mensaje m = solicitudes(emp, u, pref, p, ver, sucursales, instante);
                if (m != null) {
                    out.add(m);
                }
            }
            if (pref.equiposActivo(u.rol()) && puedeEquipos(p)) {
                if (equipos == null) {
                    equipos = new Equipos(instante);
                }
                out.addAll(equipos(emp, u, pref, ver, equipos));
            }
            if (pref.semanal() && p.contains(Permiso.ANALITICA) && ahora.getDayOfWeek() == DayOfWeek.MONDAY
                    && ahora.getHour() >= 8 && ahora.getHour() < 12) {
                LocalDate lunes = hoy.minusWeeks(1);
                if (!enviado(u.id(), "SEM:" + lunes)) {
                    out.add(semanal(emp, u, pref, ver, lunes));
                }
            }
        }
        return out;
    }

    public void marcar(Long usuarioId, List<String> claves) {
        for (String c : claves) {
            jdbc.update("""
                    INSERT INTO aviso_enviado (empresa_id, usuario_id, clave) VALUES (?, ?, ?)
                    ON CONFLICT DO NOTHING
                    """, TenantContext.require(), usuarioId, c);
        }
    }

    /** Lo enviado hace más de 120 días ya no sirve para evitar repetidos. */
    public int limpiar() {
        return jdbc.update("DELETE FROM aviso_enviado WHERE enviado_en < now() - interval '120 days'");
    }

    // ================================================================ correos de la cuenta

    /**
     * Le avisa a un administrador que le pasaron la titularidad de la cuenta. Si el correo no sale, no pasa nada:
     * la solicitud también le aparece en el panel.
     */
    public void avisarTransferencia(Long paraUsuarioId, String deCorreo) {
        Empresa emp = empresa();
        Usuario u = usuario(paraUsuarioId);
        Correo c = new Correo("Te pasaron la titularidad de la cuenta de " + emp.nombre(), emp.nombre())
                .titulo("Te pasaron la titularidad")
                .parrafo(deCorreo + " quiere que seas el titular de la cuenta de " + emp.nombre() + " en Presente.")
                .parrafo("El titular responde por la cuenta: nadie lo puede desactivar, es el único que desactiva a otros "
                        + "administradores y decide sobre el plan y los datos de la empresa. Para aceptar o rechazar, "
                        + "entra al panel en Usuarios del panel.")
                .boton("Abrir Usuarios del panel", liga(emp, "/usuarios"));
        String motivo = "Recibes este correo porque eres administrador de " + emp.nombre() + " en Presente.";
        try {
            sender.enviar(new Mensaje(u.id(), u.correo(), remitente(emp), emp.responderA(), c.asunto(),
                    c.htmlSinBaja(motivo), c.textoSinBaja(motivo), null, List.of()));
        } catch (MailException ex) {
            log.warn("No salió el aviso de titularidad para el usuario {}: {}", paraUsuarioId, ex.getMessage());
        }
    }

    // ================================================================ baja desde la liga del correo

    public BajaDto baja(String token, String tipo, boolean confirmar) {
        String t = List.of(RESUMEN_DIA, EXTRA, SOLICITUDES, SEMANAL, EQUIPOS, "TODOS").contains(tipo) ? tipo : "TODOS";
        List<BajaDto> r = jdbc.query("SELECT empresa, correo FROM aviso_baja(?, ?, ?)",
                (rs, i) -> new BajaDto(rs.getString("empresa"), ocultar(rs.getString("correo")), t, confirmar),
                token, t, confirmar);
        if (r.isEmpty()) {
            throw BusinessException.notFound("Esta liga ya no es válida. Entra al panel para cambiar tus avisos.");
        }
        return r.get(0);
    }

    // ================================================================ correos

    private Mensaje resumenDia(Empresa emp, Usuario u, Pref pref, Optional<Set<Long>> ver, EnVivoDto vivo,
                               Map<Long, String> sucursales, LocalDate hoy, boolean prueba) {
        List<String> claves = prueba ? List.of() : List.of("DIA:" + hoy);
        List<EnVivoEmpleadoDto> gente = vivo.empleados().stream()
                .filter(x -> ver.map(s -> s.contains(x.empleadoId())).orElse(true))
                .toList();
        Map<Long, Long> sucursalDe = sucursalDe();
        int conTurno = 0, checaron = 0;
        List<Fila> sinEntrada = Correo.filas();
        List<Fila> tarde = Correo.filas();
        for (EnVivoEmpleadoDto x : gente) {
            if (!List.of("DESCANSO", "FESTIVO", "SIN_TURNO").contains(x.estado())) {
                conTurno++;
            }
            if ("DENTRO".equals(x.estado()) || "SALIO".equals(x.estado()) || "COMIENDO".equals(x.estado())) {
                checaron++;
            }
            String quien = x.nombre() + lugar(sucursales, sucursalDe.get(x.empleadoId()));
            if ("SIN_LLEGAR".equals(x.estado())) {
                String turno = x.horaTurno() == null ? "" : "turno " + x.horaTurno().split("–")[0];
                sinEntrada.add(new Fila(quien, turno));
            }
            if (x.minutosRetardo() > 0) {
                tarde.add(new Fila(quien, (x.entrada() == null ? "" : x.entrada() + " ") + "(" + x.minutosRetardo() + " min)"));
            }
        }
        List<Fila> sinSalida = sinSalidaAyer(ver, sucursales, hoy.minusDays(1));
        List<Fila> comidaLarga = comidaLargaAyer(ver, sucursales, hoy.minusDays(1));
        if (!prueba && sinEntrada.isEmpty() && tarde.isEmpty() && sinSalida.isEmpty() && comidaLarga.isEmpty()) {
            return vacio(u, claves);
        }

        String fecha = DIA_LARGO.format(hoy);
        Correo c = new Correo(asuntoDia(sinEntrada.size(), tarde.size(), sinSalida.size(), fecha), emp.nombre())
                .titulo(saludo(u))
                .parrafo("Así va hoy, " + fecha + ", en " + alcanceTexto(u) + " (" + conTurno
                        + (conTurno == 1 ? " persona" : " personas") + " con turno).")
                .numeros(List.of(
                        new Numero(String.valueOf(checaron), "ya checaron", Correo.TONO_NORMAL),
                        new Numero(String.valueOf(sinEntrada.size()), "sin entrada",
                                sinEntrada.isEmpty() ? Correo.TONO_NORMAL : Correo.TONO_MAL),
                        new Numero(String.valueOf(tarde.size()), "llegaron tarde", Correo.TONO_NORMAL),
                        new Numero(String.valueOf(sinSalida.size()), "sin salida ayer", Correo.TONO_NORMAL)));
        if (prueba && sinEntrada.isEmpty() && tarde.isEmpty() && sinSalida.isEmpty()) {
            c.parrafo("Por ahora no hay nada que reportar. Así se verá tu resumen cuando lo haya.");
        }
        c.seccion("Sin entrada todavía", sinEntrada)
                .seccion("Llegaron tarde", tarde)
                .seccion("No checaron salida ayer", sinSalida)
                .seccion("Comida larga ayer", comidaLarga)
                .boton("Abrir en el panel", liga(emp, "/en-vivo"));
        return mensaje(emp, u, pref, c, RESUMEN_DIA,
                prueba ? "Este es un correo de prueba de tu resumen del día."
                        : "Recibes este correo porque activaste el resumen del día.", claves);
    }

    private Mensaje extra(Empresa emp, Usuario u, Pref pref, Optional<Set<Long>> ver, Map<Long, String> sucursales) {
        record Alerta(long id, long empleadoId, String nombre, Long sucursalId, String tipo, LocalDate fecha) {
        }
        List<Alerta> alertas = jdbc.query("""
                        SELECT a.alerta_id, a.empleado_id, a.tipo, a.fecha_referencia, e.sucursal_id,
                               trim(e.nombre || ' ' || e.apellido_paterno || ' ' || coalesce(e.apellido_materno, '')) AS nombre
                        FROM alerta a
                        JOIN empleado e ON e.empleado_id = a.empleado_id
                        WHERE a.estado = 'ABIERTA'
                          AND a.tipo = ANY (?::text[])
                          AND a.creado_en >= ?
                          AND a.creado_en > now() - interval '7 days'
                          AND NOT EXISTS (SELECT 1 FROM aviso_enviado v
                                          WHERE v.usuario_id = ? AND v.clave = 'ALE:' || a.alerta_id)
                        ORDER BY a.creado_en
                        """,
                (rs, i) -> new Alerta(rs.getLong("alerta_id"), rs.getLong("empleado_id"), rs.getString("nombre"),
                        rs.getObject("sucursal_id", Long.class), rs.getString("tipo"),
                        rs.getObject("fecha_referencia", LocalDate.class)),
                "{" + String.join(",", TIPOS_EXTRA) + "}", Timestamp.from(pref.activadoEn()), u.id());
        List<String> claves = alertas.stream().map(a -> "ALE:" + a.id()).toList();
        List<Alerta> mias = alertas.stream().filter(a -> ver.map(s -> s.contains(a.empleadoId())).orElse(true)).toList();
        if (alertas.isEmpty()) {
            return null;
        }
        if (mias.isEmpty()) {
            return vacio(u, claves);
        }
        List<Fila> filas = Correo.filas();
        for (Alerta a : mias) {
            filas.add(new Fila(a.nombre() + lugar(sucursales, a.sucursalId()), tipoExtra(a.tipo(), a.fecha())));
        }
        String asunto = mias.size() == 1 ? "Horas extra: 1 alerta nueva" : "Horas extra: " + mias.size() + " alertas nuevas";
        Correo c = new Correo(asunto, emp.nombre())
                .titulo("Alertas de horas extra")
                .parrafo("Estas personas pasaron los límites de horas extra de la Ley Federal del Trabajo. "
                        + "Revísalo antes del cierre de la nómina.")
                .seccion(mias.size() == 1 ? "1 alerta" : mias.size() + " alertas", filas)
                .boton("Ver jornadas y alertas", liga(emp, "/jornadas"));
        return mensaje(emp, u, pref, c, EXTRA, "Recibes este correo porque activaste las alertas de horas extra.", claves);
    }

    private Mensaje solicitudes(Empresa emp, Usuario u, Pref pref, Set<Permiso> p, Optional<Set<Long>> ver,
                                Map<Long, String> sucursales, Instant ahora) {
        Timestamp desde = Timestamp.from(pref.activadoEn());
        List<String> claves = new ArrayList<>();
        List<Fila> permisos = Correo.filas();
        List<Fila> aclaraciones = Correo.filas();
        if (p.contains(Permiso.INCIDENCIAS_APROBAR)) {
            jdbc.query("""
                            SELECT i.incidencia_id, i.empleado_id, e.sucursal_id, t.nombre AS tipo, i.fecha_inicio, i.fecha_fin,
                                   trim(e.nombre || ' ' || e.apellido_paterno || ' ' || coalesce(e.apellido_materno, '')) AS nombre
                            FROM incidencia i
                            JOIN empleado e ON e.empleado_id = i.empleado_id
                            JOIN tipo_incidencia t ON t.tipo_incidencia_id = i.tipo_incidencia_id
                            WHERE i.estado = 'SOLICITADA' AND i.solicitado_por_empleado AND i.creado_en >= ?
                              AND NOT EXISTS (SELECT 1 FROM aviso_enviado v
                                              WHERE v.usuario_id = ? AND v.clave = 'INC:' || i.incidencia_id)
                            ORDER BY i.creado_en
                            """, rs -> {
                        claves.add("INC:" + rs.getLong("incidencia_id"));
                        long empleadoId = rs.getLong("empleado_id");
                        if (ver.map(x -> x.contains(empleadoId)).orElse(true)) {
                            LocalDate a = rs.getObject("fecha_inicio", LocalDate.class);
                            LocalDate b = rs.getObject("fecha_fin", LocalDate.class);
                            permisos.add(new Fila(rs.getString("nombre") + lugar(sucursales, rs.getObject("sucursal_id", Long.class)),
                                    rs.getString("tipo") + " · " + DIA_CORTO.format(a) + (a.equals(b) ? "" : " al " + DIA_CORTO.format(b))));
                        }
                    }, desde, u.id());
        }
        if (p.contains(Permiso.ACLARACIONES_CONTESTAR)) {
            jdbc.query("""
                            SELECT c.aclaracion_id, c.empleado_id, e.sucursal_id, c.fecha,
                                   trim(e.nombre || ' ' || e.apellido_paterno || ' ' || coalesce(e.apellido_materno, '')) AS nombre
                            FROM aclaracion c
                            JOIN empleado e ON e.empleado_id = c.empleado_id
                            WHERE c.estado = 'PENDIENTE' AND c.creado_en >= ?
                              AND NOT EXISTS (SELECT 1 FROM aviso_enviado v
                                              WHERE v.usuario_id = ? AND v.clave = 'ACL:' || c.aclaracion_id)
                            ORDER BY c.creado_en
                            """, rs -> {
                        claves.add("ACL:" + rs.getLong("aclaracion_id"));
                        long empleadoId = rs.getLong("empleado_id");
                        if (ver.map(x -> x.contains(empleadoId)).orElse(true)) {
                            aclaraciones.add(new Fila(rs.getString("nombre") + lugar(sucursales, rs.getObject("sucursal_id", Long.class)),
                                    "checadas del " + DIA_CORTO.format(rs.getObject("fecha", LocalDate.class))));
                        }
                    }, desde, u.id());
        }
        List<Fila> extras = Correo.filas();
        if (p.contains(Permiso.CHECADAS_APROBAR)) {
            // Días ya cerrados con extra por aprobar (la clave lleva los minutos: si cambian, se vuelve a avisar).
            jdbc.query("""
                            SELECT j.empleado_id, j.fecha, j.minutos_extra, e.sucursal_id,
                                   trim(e.nombre || ' ' || e.apellido_paterno || ' ' || coalesce(e.apellido_materno, '')) AS nombre
                            FROM jornada_dia j
                            JOIN empleado e ON e.empleado_id = j.empleado_id
                            WHERE j.extra_estado = 'POR_APROBAR' AND j.estado <> 'EN_CURSO' AND j.calculado_en >= ?
                              AND j.fecha > current_date - 45
                              AND NOT EXISTS (SELECT 1 FROM aviso_enviado v WHERE v.usuario_id = ?
                                              AND v.clave = 'EXP:' || j.empleado_id || ':' || j.fecha || ':' || j.minutos_extra)
                            ORDER BY j.fecha, nombre
                            """, rs -> {
                        long empleadoId = rs.getLong("empleado_id");
                        LocalDate f = rs.getObject("fecha", LocalDate.class);
                        int min = rs.getInt("minutos_extra");
                        claves.add("EXP:" + empleadoId + ":" + f + ":" + min);
                        if (ver.map(x -> x.contains(empleadoId)).orElse(true)) {
                            extras.add(new Fila(rs.getString("nombre") + lugar(sucursales, rs.getObject("sucursal_id", Long.class)),
                                    DIA_CORTO.format(f) + " · " + duracion(min) + " de extra"));
                        }
                    }, desde, u.id());
        }
        if (claves.isEmpty()) {
            return null;
        }
        if (permisos.isEmpty() && aclaraciones.isEmpty() && extras.isEmpty()) {
            return vacio(u, claves);
        }
        // Se juntan: como mucho un correo por hora.
        Timestamp ultimo = jdbc.queryForObject("""
                SELECT max(enviado_en) FROM aviso_enviado
                WHERE usuario_id = ? AND (clave LIKE 'INC:%' OR clave LIKE 'ACL:%' OR clave LIKE 'EXP:%')
                """, Timestamp.class, u.id());
        if (ultimo != null && ultimo.toInstant().plus(ENTRE_LOTES).isAfter(ahora)) {
            return null;
        }
        int n = permisos.size() + aclaraciones.size() + extras.size();
        String asunto = permisos.isEmpty() && aclaraciones.isEmpty()
                ? (extras.size() == 1 ? "1 día con horas extra por aprobar" : extras.size() + " días con horas extra por aprobar")
                : n == 1 ? "1 pendiente por revisar" : n + " pendientes por revisar";
        Correo c = new Correo(asunto, emp.nombre())
                .titulo("Pendientes por revisar")
                .parrafo("Esto espera tu respuesta en el panel.")
                .seccion("Permisos y vacaciones", permisos)
                .seccion("Aclaraciones de checadas", aclaraciones)
                .seccion("Horas extra por aprobar (no pasan a nómina hasta revisarlas)", extras)
                .boton("Revisar en el panel", liga(emp, !extras.isEmpty() && permisos.isEmpty() && aclaraciones.isEmpty()
                        ? "/jornadas?vista=extra" : permisos.isEmpty() ? "/checadas" : "/incidencias"));
        return mensaje(emp, u, pref, c, SOLICITUDES, "Recibes este correo porque activaste los avisos de solicitudes del portal.",
                claves);
    }

    private Mensaje semanal(Empresa emp, Usuario u, Pref pref, Optional<Set<Long>> ver, LocalDate lunes) {
        List<String> claves = List.of("SEM:" + lunes);
        Semana esta = semana(ver, lunes);
        Semana antes = semana(ver, lunes.minusWeeks(1));
        if (esta.conEntrada() == 0 && esta.faltas() == 0 && esta.minutosExtra() == 0) {
            return vacio(u, claves);
        }
        String rango = DIA_CORTO.format(lunes) + " al " + DIA_CORTO.format(lunes.plusDays(6));
        List<Fila> retardos = Correo.filas();
        String filtro = ver.map(s -> " AND j.empleado_id = ANY (?::bigint[])").orElse("");
        List<Object> args = new ArrayList<>(List.of(lunes, lunes.plusDays(6)));
        ver.ifPresent(s -> args.add(arreglo(s)));
        jdbc.query("""
                SELECT trim(e.nombre || ' ' || e.apellido_paterno || ' ' || coalesce(e.apellido_materno, '')) AS nombre,
                       count(*) AS retardos, sum(j.minutos_retardo) AS minutos
                FROM jornada_dia j JOIN empleado e ON e.empleado_id = j.empleado_id
                WHERE j.fecha BETWEEN ? AND ? AND j.minutos_retardo > 0""" + filtro + """
                 GROUP BY e.empleado_id, e.nombre, e.apellido_paterno, e.apellido_materno
                ORDER BY count(*) DESC, sum(j.minutos_retardo) DESC LIMIT 5
                """, rs -> {
            retardos.add(new Fila(rs.getString("nombre"),
                    rs.getInt("retardos") + (rs.getInt("retardos") == 1 ? " retardo" : " retardos") + " · "
                            + rs.getInt("minutos") + " min"));
        }, args.toArray());

        Correo c = new Correo("Tu semana: " + pct(esta.puntualidad()) + " de puntualidad", emp.nombre())
                .titulo("Resumen de la semana")
                .parrafo("Del " + rango + " en " + alcanceTexto(u) + ", contra la semana anterior.")
                .numeros(List.of(
                        new Numero(pct(esta.puntualidad()), "puntualidad" + delta(esta.puntualidad(), antes.puntualidad()),
                                tono(esta.puntualidad(), antes.puntualidad(), true)),
                        new Numero(String.valueOf(esta.retardos()), "retardos" + delta(esta.retardos(), antes.retardos()),
                                tono(esta.retardos(), antes.retardos(), false)),
                        new Numero(String.valueOf(esta.faltas()), "faltas" + delta(esta.faltas(), antes.faltas()),
                                tono(esta.faltas(), antes.faltas(), false)),
                        new Numero(horas(esta.minutosExtra()), "horas extra", Correo.TONO_NORMAL)))
                .seccion("Más retardos en la semana", retardos)
                .boton("Ver analítica", liga(emp, "/analitica"));
        return mensaje(emp, u, pref, c, SEMANAL, "Recibes este correo porque activaste el resumen semanal.", claves);
    }

    // ================================================================ equipos sin conexión

    /** Un equipo de la empresa que checa (tablet o celular de cuadrilla). */
    private record Equipo(long id, String nombre, String tipo, long sucursalId, String sucursal, Instant ultima,
                          Instant conectadoDesde, Integer bateria, Instant bateriaBajaDesde, Integer pendientes) {

        boolean enLinea(Instant ahora) {
            return Duration.between(ultima, ahora).toMinutes() < mx.com.checador.kiosco.KioscoService.MINUTOS_EN_LINEA;
        }

        /** "La tablet Recepción" o "El celular de cuadrilla Obra 3". */
        String articulo() {
            return "CUADRILLA".equals(tipo) ? "El celular de cuadrilla " + nombre : "La tablet " + nombre;
        }
    }

    private record Ventana(Instant inicio, Instant fin) {
        boolean contiene(Instant t) {
            return !t.isBefore(inicio) && t.isBefore(fin);
        }
    }

    /** Lo que se consulta una sola vez por vuelta del job y comparten todos los usuarios. */
    private final class Equipos {
        final Instant ahora;
        final List<Equipo> lista;
        final Map<Long, List<Ventana>> ventanas = new HashMap<>();
        Map<Long, Long> sucursalDe;

        Equipos(Instant ahora) {
            this.ahora = ahora;
            this.lista = jdbc.query("""
                    SELECT d.dispositivo_id, coalesce(nullif(trim(d.nombre), ''), d.codigo) AS nombre, d.tipo,
                           d.sucursal_id, s.nombre AS sucursal, d.ultima_conexion, d.conectado_desde, d.bateria,
                           d.bateria_baja_desde, d.pendientes_cola
                    FROM dispositivo d
                    JOIN sucursal s ON s.sucursal_id = d.sucursal_id
                    WHERE d.activo AND s.activo AND d.tipo <> 'PERSONAL'
                      AND d.token_hash IS NOT NULL AND d.ultima_conexion IS NOT NULL
                    ORDER BY s.nombre, nombre
                    """, (rs, i) -> new Equipo(rs.getLong("dispositivo_id"), rs.getString("nombre"), rs.getString("tipo"),
                    rs.getLong("sucursal_id"), rs.getString("sucursal"), rs.getTimestamp("ultima_conexion").toInstant(),
                    instante(rs.getTimestamp("conectado_desde")), (Integer) rs.getObject("bateria", Integer.class),
                    instante(rs.getTimestamp("bateria_baja_desde")), (Integer) rs.getObject("pendientes_cola", Integer.class)));
        }

        /** Sucursales que ve el usuario: todas, o las de la gente a su cargo. */
        Set<Long> sucursalesDe(Optional<Set<Long>> ver) {
            if (ver.isEmpty()) {
                return lista.stream().map(Equipo::sucursalId).collect(Collectors.toSet());
            }
            if (sucursalDe == null) {
                sucursalDe = sucursalDe();
            }
            Set<Long> s = new HashSet<>();
            for (Long emp : ver.get()) {
                Long suc = sucursalDe.get(emp);
                if (suc != null) {
                    s.add(suc);
                }
            }
            return s;
        }

        /** Horario de turnos de la sucursal que está corriendo ahora (o null si nadie trabaja a esta hora). */
        Ventana horario(long sucursalId) {
            List<Ventana> v = ventanas.computeIfAbsent(sucursalId, id -> horarioDelDia(id, ahora));
            return v.stream().filter(x -> x.contiene(ahora)).findFirst().orElse(null);
        }
    }

    private static Instant instante(Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    /**
     * Desde 30 minutos antes de la primera entrada hasta la última salida de los turnos de la sucursal,
     * con los turnos de ayer (los que cruzan la medianoche) y de hoy. Día festivo o de descanso: sin horario.
     */
    private List<Ventana> horarioDelDia(long sucursalId, Instant ahora) {
        ZoneId zona = zonas.deSucursal(sucursalId);
        LocalDate hoy = ahora.atZone(zona).toLocalDate();
        List<Long> empleados = jdbc.queryForList(
                "SELECT empleado_id FROM empleado WHERE activo AND sucursal_id = ?", Long.class, sucursalId);
        List<Ventana> out = new ArrayList<>();
        for (LocalDate fecha : List.of(hoy.minusDays(1), hoy)) {
            Boolean festivo = jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM dia_festivo WHERE fecha = ? AND (sucursal_id IS NULL OR sucursal_id = ?))
                    """, Boolean.class, fecha, sucursalId);
            if (Boolean.TRUE.equals(festivo)) {
                continue;
            }
            Instant inicio = null;
            Instant fin = null;
            Set<Long> turnosVistos = new HashSet<>();
            for (Long emp : empleados) {
                Optional<mx.com.checador.horario.TurnoDelDiaService.TurnoDelDia> t = turnoDelDia.resolver(emp, fecha);
                if (t.isEmpty() || t.get().descanso() || !Boolean.TRUE.equals(t.get().turno().getActivo())
                        || !turnosVistos.add(t.get().turno().getTurnoId())) {
                    continue;
                }
                var turno = t.get().turno();
                Instant e = fecha.atTime(turno.getHoraEntrada()).atZone(zona).toInstant().minus(ANTES_DE_ENTRADA);
                LocalDate diaSalida = Boolean.TRUE.equals(turno.getCruzaMedianoche()) ? fecha.plusDays(1) : fecha;
                Instant s = diaSalida.atTime(turno.getHoraSalida()).atZone(zona).toInstant();
                inicio = inicio == null || e.isBefore(inicio) ? e : inicio;
                fin = fin == null || s.isAfter(fin) ? s : fin;
            }
            if (inicio != null) {
                out.add(new Ventana(inicio, fin));
            }
        }
        return out;
    }

    /** Un correo por cada equipo que cayó, que volvió o que trae batería baja, de las sucursales del usuario. */
    private List<Mensaje> equipos(Empresa emp, Usuario u, Pref pref, Optional<Set<Long>> ver, Equipos eq) {
        List<Mensaje> out = new ArrayList<>();
        Set<Long> mias = eq.sucursalesDe(ver);
        Instant ahora = eq.ahora;
        Map<Long, Equipo> porId = new HashMap<>();
        for (Equipo e : eq.lista) {
            porId.put(e.id(), e);
        }

        // Regresos: equipos de los que se le avisó la caída y que ya volvieron a reportar.
        List<String> avisadas = jdbc.queryForList("""
                SELECT c.clave FROM aviso_enviado c
                WHERE c.usuario_id = ? AND c.clave LIKE 'EQC:%' AND c.enviado_en > now() - interval '3 days'
                  AND NOT EXISTS (SELECT 1 FROM aviso_enviado r
                                  WHERE r.usuario_id = c.usuario_id AND r.clave = 'EQR:' || substr(c.clave, 5))
                """, String.class, u.id());
        for (String clave : avisadas) {
            String[] partes = clave.split(":");
            if (partes.length != 3) {
                continue;
            }
            Equipo e = porId.get(Long.parseLong(partes[1]));
            Instant cayo = Instant.ofEpochSecond(Long.parseLong(partes[2]));
            if (e == null || !e.enLinea(ahora) || e.conectadoDesde() == null || !e.conectadoDesde().isAfter(cayo)) {
                continue;
            }
            pref = conToken(u, pref);
            out.add(regreso(emp, u, pref, e, cayo, "EQR:" + partes[1] + ":" + partes[2]));
        }

        for (Equipo e : eq.lista) {
            if (!mias.contains(e.sucursalId())) {
                continue;
            }
            Ventana v = eq.horario(e.sucursalId());
            if (v == null) {
                continue; // fuera del horario de turnos: apagarla de noche no es noticia
            }
            if (!e.enLinea(ahora)) {
                // Lo que cuenta es el tiempo sin reportar dentro del horario (si se apagó de noche, desde que empezó).
                Instant desde = e.ultima().isAfter(v.inicio()) ? e.ultima() : v.inicio();
                long min = Duration.between(desde, ahora).toMinutes();
                String clave = "EQC:" + e.id() + ":" + e.ultima().getEpochSecond();
                if (min >= pref.equiposMin() && !enviado(u.id(), clave)) {
                    pref = conToken(u, pref);
                    out.add(caida(emp, u, pref, e, ahora, clave));
                }
            } else if (e.bateriaBajaDesde() != null && e.bateria() != null && e.bateria() < 30) {
                String clave = "BAT:" + e.id() + ":" + e.bateriaBajaDesde().getEpochSecond();
                if (!enviado(u.id(), clave)) {
                    pref = conToken(u, pref);
                    out.add(bateria(emp, u, pref, e, clave));
                }
            }
        }
        return out;
    }

    /** Los administradores reciben este aviso sin haber guardado preferencias: la liga de baja necesita su fila. */
    private Pref conToken(Usuario u, Pref pref) {
        if (pref.token() != null) {
            return pref;
        }
        jdbc.update("""
                INSERT INTO aviso_preferencia (empresa_id, usuario_id, token_baja) VALUES (?, ?, ?)
                ON CONFLICT (empresa_id, usuario_id) DO NOTHING
                """, TenantContext.require(), u.id(), token());
        return pref(u.id()).orElse(pref);
    }

    private Mensaje caida(Empresa emp, Usuario u, Pref pref, Equipo e, Instant ahora, String clave) {
        ZoneId zona = zonas.deSucursal(e.sucursalId());
        String desde = cuando(e.ultima(), ahora, zona);
        long min = Duration.between(e.ultima(), ahora).toMinutes();
        List<Fila> filas = Correo.filas();
        filas.add(new Fila("Sucursal", e.sucursal()));
        filas.add(new Fila("Último reporte", desde + (e.bateria() == null ? "" : " · batería " + e.bateria() + "%")));
        if (e.pendientes() != null && e.pendientes() > 0) {
            filas.add(new Fila("Por enviar", e.pendientes() == 1 ? "1 checada guardada en el equipo"
                    : e.pendientes() + " checadas guardadas en el equipo"));
        }
        Correo c = new Correo(e.articulo() + " de " + e.sucursal() + " no reporta desde " + desde, emp.nombre())
                .titulo(e.articulo() + " no reporta")
                .banda("Sin conexión hace " + duracion(min) + " · en horario de turnos")
                .seccion("Detalle", filas)
                .parrafo("Revisa que esté prendida, conectada a la corriente y con internet. Las checadas que se hagan "
                        + "sin conexión no se pierden: se envían solas cuando regresa la señal.")
                .boton("Ver tablets y celulares", liga(emp, "/tablets"));
        return mensaje(emp, u, pref, c, EQUIPOS,
                "Recibes este correo porque tienes activado el aviso de equipos sin conexión.", List.of(clave));
    }

    private Mensaje regreso(Empresa emp, Usuario u, Pref pref, Equipo e, Instant cayo, String clave) {
        ZoneId zona = zonas.deSucursal(e.sucursalId());
        Instant volvio = e.conectadoDesde();
        Integer enviadas = jdbc.queryForObject("""
                SELECT count(*) FROM checada
                WHERE dispositivo_id = ? AND sin_conexion AND ts_checada >= ? AND ts_checada <= ?
                """, Integer.class, e.id(), Timestamp.from(cayo), Timestamp.from(volvio));
        List<Fila> filas = Correo.filas();
        filas.add(new Fila("Sin conexión", cuando(cayo, volvio, zona) + " a " + HORA.format(volvio.atZone(zona))
                + " (" + duracion(Duration.between(cayo, volvio).toMinutes()) + ")"));
        filas.add(new Fila("Se enviaron", enviadas == null || enviadas == 0 ? "ninguna checada pendiente"
                : enviadas == 1 ? "1 checada guardada" : enviadas + " checadas guardadas"));
        Correo c = new Correo(e.articulo() + " volvió a conectarse", emp.nombre())
                .titulo(e.articulo() + " volvió a conectarse")
                .parrafo(e.sucursal() + " ya está reportando otra vez.")
                .seccion("Detalle", filas)
                .boton("Ver checadas", liga(emp, "/checadas"));
        return mensaje(emp, u, pref, c, EQUIPOS,
                "Recibes este correo porque tienes activado el aviso de equipos sin conexión.", List.of(clave));
    }

    private Mensaje bateria(Empresa emp, Usuario u, Pref pref, Equipo e, String clave) {
        Correo c = new Correo(e.articulo() + " de " + e.sucursal() + " tiene batería baja (" + e.bateria() + "%)",
                emp.nombre())
                .titulo("Batería baja: " + e.bateria() + "%")
                .parrafo(e.articulo() + " de " + e.sucursal() + " se va a apagar pronto. Conéctala a la corriente "
                        + "para que no deje de checar.")
                .boton("Ver tablets y celulares", liga(emp, "/tablets"));
        return mensaje(emp, u, pref, c, EQUIPOS,
                "Recibes este correo porque tienes activado el aviso de equipos sin conexión.", List.of(clave));
    }

    /** "7:32", "ayer 22:10" o "2 dic 18:05". */
    private static String cuando(Instant t, Instant ahora, ZoneId zona) {
        LocalDate dia = t.atZone(zona).toLocalDate();
        LocalDate hoy = ahora.atZone(zona).toLocalDate();
        String hora = HORA.format(t.atZone(zona));
        if (dia.equals(hoy)) {
            return "las " + hora;
        }
        return (dia.equals(hoy.minusDays(1)) ? "ayer " : "el " + DIA_CORTO.format(dia) + " ") + hora;
    }

    /** "34 min", "2 h 5 min", "3 días". */
    private static String duracion(long minutos) {
        if (minutos < 60) {
            return minutos + " min";
        }
        if (minutos < 24 * 60) {
            long h = minutos / 60;
            long m = minutos % 60;
            return h + " h" + (m == 0 ? "" : " " + m + " min");
        }
        long d = minutos / (24 * 60);
        return d == 1 ? "1 día" : d + " días";
    }

    // ================================================================ datos

    private record Usuario(Long id, String correo, Rol rol, Long empleadoId, String nombre) {
    }

    /** equipos null = lo de su rol (encendido para administradores). */
    private record Pref(boolean resumenDia, int hora, String dias, boolean extra, boolean solicitudes, boolean semanal,
                        String token, Instant activadoEn, Boolean equipos, int equiposMin) {
        static final Pref NINGUNA = new Pref(false, 10, "LUN_SAB", false, false, false, null, Instant.now(), null, 30);

        Pref conToken(String t) {
            return new Pref(resumenDia, hora, dias, extra, solicitudes, semanal, t, activadoEn, equipos, equiposMin);
        }

        boolean equiposActivo(Rol rol) {
            return equipos != null ? equipos : rol == Rol.ADMIN_RH;
        }
    }

    private record Empresa(Long id, String clave, String nombre, String remitenteNombre, String responderA,
                           boolean activa) {
    }

    private record Semana(int conEntrada, int puntuales, Double puntualidad, int retardos, int faltas, int minutosExtra) {
    }

    private CurrentUser yo() {
        CurrentUser yo = currentUser.requerido();
        if (yo.rol() != Rol.ADMIN_RH && yo.rol() != Rol.JEFE_AREA) {
            throw BusinessException.forbidden("Los avisos por correo son para los usuarios del panel de la empresa.");
        }
        return yo;
    }

    private Usuario usuario(Long id) {
        return jdbc.query(SQL_USUARIO + " WHERE u.usuario_id = ?", (rs, i) -> usuario(rs), id).stream().findFirst()
                .orElseThrow(() -> BusinessException.notFound("El usuario no existe."));
    }

    private static final String SQL_USUARIO = """
            SELECT u.usuario_id, u.correo, u.rol, u.empleado_id, e.nombre AS nombre_empleado
            FROM usuario u LEFT JOIN empleado e ON e.empleado_id = u.empleado_id
            """;

    private static Usuario usuario(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Usuario(rs.getLong("usuario_id"), rs.getString("correo"), Rol.valueOf(rs.getString("rol")),
                rs.getObject("empleado_id", Long.class), rs.getString("nombre_empleado"));
    }

    /** También sirve para un usuario sin fila de preferencias (LEFT JOIN): todo apagado salvo lo de su rol. */
    private static Pref pref(java.sql.ResultSet rs) throws java.sql.SQLException {
        Timestamp activado = rs.getTimestamp("activado_en");
        if (activado == null) {
            return Pref.NINGUNA;
        }
        int min = rs.getInt("equipos_minutos");
        return new Pref(rs.getBoolean("resumen_dia"), rs.getInt("resumen_hora"), rs.getString("resumen_dias"),
                rs.getBoolean("extra"), rs.getBoolean("solicitudes"), rs.getBoolean("semanal"),
                rs.getString("token_baja"), activado.toInstant(), (Boolean) rs.getObject("equipos", Boolean.class),
                min == 0 ? 30 : min);
    }

    private Optional<Pref> pref(Long usuarioId) {
        return jdbc.query("SELECT * FROM aviso_preferencia WHERE usuario_id = ?", (rs, i) -> pref(rs), usuarioId)
                .stream().findFirst();
    }

    /**
     * Usuarios activos del panel con algún aviso encendido. Los administradores sin fila de preferencias
     * entran por el aviso de equipos, que para ellos está encendido de inicio.
     */
    private List<Object[]> suscritos() {
        // Se piden también las columnas de la preferencia: pref(rs) las lee (vacías si no tiene fila).
        return jdbc.query("""
                SELECT u.usuario_id, u.correo, u.rol, u.empleado_id, e.nombre AS nombre_empleado,
                       ap.activado_en, ap.resumen_dia, ap.resumen_hora, ap.resumen_dias, ap.extra, ap.solicitudes,
                       ap.semanal, ap.token_baja, ap.equipos, ap.equipos_minutos
                FROM usuario u LEFT JOIN empleado e ON e.empleado_id = u.empleado_id
                LEFT JOIN aviso_preferencia ap ON ap.usuario_id = u.usuario_id
                WHERE u.activo AND u.rol IN ('ADMIN_RH', 'JEFE_AREA')
                  AND (ap.resumen_dia OR ap.extra OR ap.solicitudes OR ap.semanal
                       OR coalesce(ap.equipos, u.rol = 'ADMIN_RH'))
                ORDER BY u.usuario_id
                """, (rs, i) -> new Object[]{usuario(rs), pref(rs)});
    }

    private Empresa empresa() {
        return jdbc.queryForObject("""
                SELECT empresa_id, clave, coalesce(nombre_comercial, razon_social) AS nombre,
                       correo_remitente_nombre, correo_responder_a, activo
                FROM empresa WHERE empresa_id = ?
                """, (rs, i) -> new Empresa(rs.getLong("empresa_id"), rs.getString("clave"), rs.getString("nombre"),
                rs.getString("correo_remitente_nombre"), rs.getString("correo_responder_a"), rs.getBoolean("activo")),
                TenantContext.require());
    }

    private Set<Permiso> permisos(Usuario u) {
        if (u.rol() == Rol.ADMIN_RH) {
            return EnumSet.allOf(Permiso.class);
        }
        if (u.rol() != Rol.JEFE_AREA) {
            return EnumSet.noneOf(Permiso.class);
        }
        return accesos.buscar(u.id()).map(AccesoUsuario::permisos).orElse(Set.of());
    }

    /** Quien ve checadas o administra tablets se entera si un equipo deja de reportar. */
    private static boolean puedeEquipos(Set<Permiso> p) {
        return p.contains(Permiso.CHECADAS_VER) || p.contains(Permiso.TABLETS_ADMIN);
    }

    private static boolean puedeSolicitudes(Set<Permiso> p) {
        return p.contains(Permiso.INCIDENCIAS_APROBAR) || p.contains(Permiso.ACLARACIONES_CONTESTAR)
                || p.contains(Permiso.CHECADAS_APROBAR);
    }

    private boolean requiereAprobacionExtra() {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT extra_requiere_aprobacion FROM empresa WHERE empresa_id = ?", Boolean.class, TenantContext.require()));
    }

    /** Quienes siguen dentro con 30 min o más de tiempo extra hoy: un aviso por persona y día. */
    private Mensaje quedandose(Empresa emp, Usuario u, Pref pref, Optional<Set<Long>> ver, EnVivoDto vivo,
                               Map<Long, String> sucursales, LocalDate hoy) {
        List<Fila> filas = Correo.filas();
        List<String> claves = new ArrayList<>();
        for (EnVivoEmpleadoDto x : vivo.empleados()) {
            if (!"DENTRO".equals(x.estado()) || x.minutosExtraHoy() < MINUTOS_QUEDANDOSE
                    || !ver.map(s -> s.contains(x.empleadoId())).orElse(true)) {
                continue;
            }
            String clave = "EXH:" + x.empleadoId() + ":" + hoy;
            if (enviado(u.id(), clave)) {
                continue;
            }
            claves.add(clave);
            filas.add(new Fila(x.nombre(), "turno " + x.horaTurno() + " · lleva " + duracion(x.minutosExtraHoy()) + " de más"));
        }
        if (filas.isEmpty()) {
            return null;
        }
        Correo c = new Correo(filas.size() == 1 ? filas.get(0).izquierda() + " sigue después de su turno"
                : filas.size() + " personas siguen después de su turno", emp.nombre())
                .titulo("Siguen después de su turno")
                .parrafo("Este tiempo quedará como horas extra por aprobar. Si no se los pediste, pídeles que "
                        + "chequen su salida; si sí, apruébalas después en Jornadas → Extra por aprobar.")
                .seccion("Hoy", filas)
                .boton("Ver en vivo", liga(emp, "/en-vivo"));
        return mensaje(emp, u, pref, c, EXTRA, "Recibes este correo porque tienes activados los avisos de horas extra.",
                claves);
    }

    /** "toda la empresa", "Centro y Norte" o "las áreas que diriges". */
    private String alcanceTexto(Usuario u) {
        if (u.rol() == Rol.ADMIN_RH) {
            return "toda la empresa";
        }
        AccesoUsuario a = accesos.buscar(u.id()).orElse(null);
        if (a == null || AccesoUsuario.TODO.equals(a.alcance())) {
            return "toda la empresa";
        }
        if (AccesoUsuario.AREAS.equals(a.alcance())) {
            return "las áreas que diriges";
        }
        List<String> nombres = jdbc.queryForList(
                "SELECT nombre FROM sucursal WHERE sucursal_id = ANY (?::bigint[]) ORDER BY nombre", String.class,
                arreglo(new HashSet<>(a.sucursales())));
        if (nombres.isEmpty()) {
            return "tus sucursales";
        }
        if (nombres.size() == 1) {
            return nombres.get(0);
        }
        return String.join(", ", nombres.subList(0, nombres.size() - 1)) + " y " + nombres.get(nombres.size() - 1);
    }

    private Map<Long, String> sucursales() {
        Map<Long, String> m = new HashMap<>();
        jdbc.query("SELECT sucursal_id, nombre FROM sucursal", rs -> {
            m.put(rs.getLong("sucursal_id"), rs.getString("nombre"));
        });
        return m;
    }

    private Map<Long, Long> sucursalDe() {
        Map<Long, Long> m = new HashMap<>();
        jdbc.query("SELECT empleado_id, sucursal_id FROM empleado WHERE sucursal_id IS NOT NULL", rs -> {
            m.put(rs.getLong("empleado_id"), rs.getLong("sucursal_id"));
        });
        return m;
    }

    private List<Fila> sinSalidaAyer(Optional<Set<Long>> ver, Map<Long, String> sucursales, LocalDate ayer) {
        List<Fila> filas = Correo.filas();
        jdbc.query("""
                SELECT a.empleado_id, e.sucursal_id, j.entrada, s.zona_horaria,
                       trim(e.nombre || ' ' || e.apellido_paterno || ' ' || coalesce(e.apellido_materno, '')) AS nombre
                FROM alerta a
                JOIN empleado e ON e.empleado_id = a.empleado_id
                LEFT JOIN jornada_dia j ON j.empleado_id = a.empleado_id AND j.fecha = a.fecha_referencia
                LEFT JOIN sucursal s ON s.sucursal_id = j.sucursal_id
                WHERE a.tipo = 'SIN_SALIDA' AND a.estado = 'ABIERTA' AND a.fecha_referencia = ?
                ORDER BY nombre
                """, rs -> {
            long empleadoId = rs.getLong("empleado_id");
            if (ver.map(x -> x.contains(empleadoId)).orElse(true)) {
                Timestamp entrada = rs.getTimestamp("entrada");
                String zona = rs.getString("zona_horaria");
                String hora = entrada == null ? "" : "entró " + HORA.format(entrada.toInstant()
                        .atZone(zona == null ? zonas.deEmpresa(TenantContext.require()) : ZoneId.of(zona)));
                filas.add(new Fila(rs.getString("nombre") + lugar(sucursales, rs.getObject("sucursal_id", Long.class)), hora));
            }
        }, ayer);
        return filas;
    }

    /** Quién se pasó de su comida checada ayer (más allá de la tolerancia del turno). */
    private List<Fila> comidaLargaAyer(Optional<Set<Long>> ver, Map<Long, String> sucursales, LocalDate ayer) {
        List<Fila> filas = Correo.filas();
        jdbc.query("""
                SELECT j.empleado_id, j.sucursal_id, j.comida_inicio, j.comida_fin, j.minutos_comida_exceso, s.zona_horaria,
                       trim(e.nombre || ' ' || e.apellido_paterno || ' ' || coalesce(e.apellido_materno, '')) AS nombre
                FROM jornada_dia j
                JOIN empleado e ON e.empleado_id = j.empleado_id
                LEFT JOIN sucursal s ON s.sucursal_id = j.sucursal_id
                WHERE j.fecha = ? AND j.minutos_comida_exceso > 0
                ORDER BY j.minutos_comida_exceso DESC, nombre
                """, rs -> {
            long empleadoId = rs.getLong("empleado_id");
            if (ver.map(x -> x.contains(empleadoId)).orElse(true)) {
                String zona = rs.getString("zona_horaria");
                ZoneId z = zona == null ? zonas.deEmpresa(TenantContext.require()) : ZoneId.of(zona);
                Timestamp ini = rs.getTimestamp("comida_inicio");
                Timestamp fin = rs.getTimestamp("comida_fin");
                String horario = ini == null || fin == null ? ""
                        : HORA.format(ini.toInstant().atZone(z)) + "–" + HORA.format(fin.toInstant().atZone(z)) + " ";
                filas.add(new Fila(rs.getString("nombre") + lugar(sucursales, rs.getObject("sucursal_id", Long.class)),
                        horario + "(+" + rs.getInt("minutos_comida_exceso") + " min)"));
            }
        }, ayer);
        return filas;
    }

    private Semana semana(Optional<Set<Long>> ver, LocalDate lunes) {
        String filtro = ver.map(s -> " AND j.empleado_id = ANY (?::bigint[])").orElse("");
        List<Object> args = new ArrayList<>(List.of(lunes, lunes.plusDays(6)));
        ver.ifPresent(s -> args.add(arreglo(s)));
        return jdbc.queryForObject("""
                SELECT count(*) FILTER (WHERE j.estado IN ('COMPLETA','EN_CURSO','SIN_SALIDA') AND j.turno_id IS NOT NULL) AS con_entrada,
                       count(*) FILTER (WHERE j.estado IN ('COMPLETA','EN_CURSO','SIN_SALIDA') AND j.turno_id IS NOT NULL
                                        AND j.minutos_retardo = 0) AS puntuales,
                       count(*) FILTER (WHERE j.minutos_retardo > 0) AS retardos,
                       count(*) FILTER (WHERE j.estado = 'FALTA') AS faltas,
                       coalesce(sum(j.minutos_extra), 0) AS minutos_extra
                FROM jornada_dia j
                WHERE j.fecha BETWEEN ? AND ?""" + filtro, (rs, i) -> {
            int con = rs.getInt("con_entrada");
            int pun = rs.getInt("puntuales");
            return new Semana(con, pun, con == 0 ? null : Math.round(pun * 1000.0 / con) / 10.0, rs.getInt("retardos"),
                    rs.getInt("faltas"), rs.getInt("minutos_extra"));
        }, args.toArray());
    }

    private boolean enviado(Long usuarioId, String clave) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM aviso_enviado WHERE usuario_id = ? AND clave = ?)", Boolean.class,
                usuarioId, clave));
    }

    // ================================================================ ayudas

    /** Toca el resumen si ya es su hora (con 2 horas de margen por si el servidor estuvo apagado) y es día elegido. */
    private static boolean tocaResumen(ZonedDateTime ahora, Pref p) {
        DayOfWeek d = ahora.getDayOfWeek();
        boolean dia = switch (p.dias()) {
            case "LUN_VIE" -> d.getValue() <= 5;
            case "LUN_SAB" -> d != DayOfWeek.SUNDAY;
            default -> true;
        };
        return dia && ahora.getHour() >= p.hora() && ahora.getHour() < p.hora() + 2;
    }

    private Mensaje mensaje(Empresa emp, Usuario u, Pref pref, Correo c, String tipo, String motivo, List<String> claves) {
        String baja = liga(emp, "/avisos/baja?t=" + pref.token() + "&tipo=" + tipo);
        return new Mensaje(u.id(), u.correo(), remitente(emp), emp.responderA(), c.asunto(),
                c.html(motivo, baja, liga(emp, "/avisos")), c.texto(motivo, baja), baja, claves);
    }

    private static Mensaje vacio(Usuario u, List<String> claves) {
        return new Mensaje(u.id(), u.correo(), null, null, null, null, null, null, claves);
    }

    private String liga(Empresa emp, String ruta) {
        String base = props.panel(emp.clave());
        // Sin subdominio por empresa (desarrollo), la clave viaja en la liga como en el portal.
        if (!props.panelUrl().contains("{clave}")) {
            ruta += (ruta.contains("?") ? "&" : "?") + "empresa=" + emp.clave();
        }
        return base + ruta;
    }

    private static String remitente(Empresa e) {
        return e.remitenteNombre() == null || e.remitenteNombre().isBlank() ? e.nombre() + " · Presente" : e.remitenteNombre();
    }

    private static String saludo(Usuario u) {
        return u.nombre() == null || u.nombre().isBlank() ? "Buenos días" : "Buenos días, " + u.nombre().trim().split("\\s+")[0];
    }

    private static String asuntoDia(int sinEntrada, int tarde, int sinSalida, String fecha) {
        List<String> partes = new ArrayList<>();
        if (sinEntrada > 0) {
            partes.add(sinEntrada + " sin entrada");
        }
        if (tarde > 0) {
            partes.add(tarde + (tarde == 1 ? " retardo" : " retardos"));
        }
        if (sinSalida > 0) {
            partes.add(sinSalida + " sin salida ayer");
        }
        return partes.isEmpty() ? "Resumen del " + fecha : "Hoy: " + String.join(", ", partes);
    }

    private static String lugar(Map<Long, String> sucursales, Long sucursalId) {
        String s = sucursalId == null ? null : sucursales.get(sucursalId);
        return s == null ? "" : " · " + s;
    }

    private static String tipoExtra(String tipo, LocalDate fecha) {
        String f = DIA_CORTO.format(fecha);
        return switch (tipo) {
            case "EXTRA_SEMANAL_EXCEDIDA" -> "Pasó el tope semanal · semana del " + f;
            case "EXTRA_FUERA_DE_LEY" -> "Fuera de ley · semana del " + f;
            case "DIAS_EXTRA_EXCEDIDOS" -> "Demasiados días con extra · semana del " + f;
            case "EXTRA_DIARIA_EXCEDIDA" -> "Más extra de la permitida · " + f;
            case "JORNADA_DIARIA_EXCEDIDA" -> "Jornada de más de 12 h · " + f;
            default -> f;
        };
    }

    private static String pct(Double v) {
        return v == null ? "—" : String.format(ES, "%.1f%%", v);
    }

    private static String horas(int minutos) {
        double h = minutos / 60.0;
        return (h >= 100 ? String.valueOf(Math.round(h)) : String.format(ES, "%.1f", h)) + " h";
    }

    private static String delta(Number a, Number b) {
        if (a == null || b == null) {
            return "";
        }
        double d = a.doubleValue() - b.doubleValue();
        if (Math.abs(d) < 0.05) {
            return " (igual)";
        }
        boolean entero = a instanceof Integer;
        String v = entero ? String.valueOf((long) Math.abs(d)) : String.format(ES, "%.1f", Math.abs(d));
        return " (" + (d > 0 ? "+" : "−") + v + (entero ? "" : " pts") + ")";
    }

    private static String tono(Number a, Number b, boolean subirEsBueno) {
        if (a == null || b == null || a.doubleValue() == b.doubleValue()) {
            return Correo.TONO_NORMAL;
        }
        boolean sube = a.doubleValue() > b.doubleValue();
        return sube == subirEsBueno ? Correo.TONO_BIEN : Correo.TONO_MAL;
    }

    private static String arreglo(Set<Long> ids) {
        return ids.stream().map(String::valueOf).collect(Collectors.joining(",", "{", "}"));
    }

    private static String limpio(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String token() {
        byte[] b = new byte[24];
        RANDOM.nextBytes(b);
        StringBuilder sb = new StringBuilder(48);
        for (byte x : b) {
            sb.append(String.format("%02x", x));
        }
        return sb.toString();
    }

    /** a***@dominio.com: la página de baja no debe exhibir el correo completo. */
    private static String ocultar(String correo) {
        int at = correo == null ? -1 : correo.indexOf('@');
        return at <= 1 ? correo : correo.charAt(0) + "***" + correo.substring(at);
    }
}
