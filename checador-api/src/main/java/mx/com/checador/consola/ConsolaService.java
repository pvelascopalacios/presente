package mx.com.checador.consola;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.consola.dto.AccesoRhDto;
import mx.com.checador.consola.dto.EmpresaConsolaDto;
import mx.com.checador.consola.dto.EmpresaCreadaDto;
import mx.com.checador.consola.dto.EmpresaDetalleDto;
import mx.com.checador.consola.dto.EquipoConsolaDto;
import mx.com.checador.consola.dto.NuevaEmpresaRequest;
import mx.com.checador.consola.dto.PagoDto;
import mx.com.checador.consola.dto.PagoRequest;
import mx.com.checador.consola.dto.SuscripcionRequest;
import mx.com.checador.consola.dto.TitularConsolaDto;
import mx.com.checador.tenant.TenantSession;
import mx.com.checador.usuario.UsuarioPanelService;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Consola de administración. Lo que cruza empresas (listar, crear, suspender vencidas) usa funciones
 * SECURITY DEFINER de la V9. Lo que se hace sobre UNA empresa fija esa empresa con TenantSession y pasa
 * por RLS como cualquier petición del panel. Toda acción queda en la bitácora de la empresa afectada,
 * sin usuario (no es un usuario de la empresa) y con el id del superadministrador en "adminConsola".
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ConsolaService {

    private static final ZoneId MX = ZoneId.of("America/Mexico_City");
    private static final int DIAS_AVISO = 5;

    private final JdbcTemplate jdbc;
    private final TenantSession tenantSession;
    private final BitacoraService bitacora;
    private final PasswordEncoder passwordEncoder;
    private final PlanesProperties planes;
    private final ConsolaProperties props;

    // -----------------------------------------------------------------
    // Consultas
    // -----------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<EmpresaConsolaDto> listar() {
        return jdbc.query("SELECT * FROM consola_empresas()", mapeador());
    }

    @Transactional(readOnly = true)
    public EmpresaDetalleDto detalle(Long empresaId) {
        EmpresaConsolaDto e = uno(empresaId);
        tenantSession.fijar(empresaId);
        List<PagoDto> pagos = jdbc.query("""
                SELECT pago_id, fecha, monto, concepto, metodo, referencia, cubre_hasta, creado_en
                FROM empresa_pago ORDER BY fecha DESC, pago_id DESC LIMIT 24
                """, (rs, i) -> new PagoDto(rs.getLong("pago_id"), rs.getObject("fecha", LocalDate.class),
                rs.getBigDecimal("monto"), rs.getString("concepto"), rs.getString("metodo"), rs.getString("referencia"),
                rs.getObject("cubre_hasta", LocalDate.class), instante(rs, "creado_en")));
        return new EmpresaDetalleDto(e, pagos, equiposFijada(), titularFijada());
    }

    // -----------------------------------------------------------------
    // Equipos: rentados o propios del cliente
    // -----------------------------------------------------------------

    /** Equipos de la empresa ya fijada (sin los celulares personales, que no se cobran). */
    private List<EquipoConsolaDto> equiposFijada() {
        return jdbc.query("""
                SELECT d.dispositivo_id, d.codigo, d.nombre, s.nombre AS sucursal, d.tipo, d.propiedad, d.activo,
                       d.token_hash IS NOT NULL AS vinculado, d.ultima_conexion, d.pendientes_cola
                FROM dispositivo d JOIN sucursal s ON s.sucursal_id = d.sucursal_id
                WHERE d.tipo <> 'PERSONAL'
                ORDER BY d.activo DESC, d.codigo
                """, (rs, i) -> new EquipoConsolaDto(rs.getLong("dispositivo_id"), rs.getString("codigo"),
                rs.getString("nombre"), rs.getString("sucursal"), rs.getString("tipo"), rs.getString("propiedad"),
                rs.getBoolean("activo"), rs.getBoolean("vinculado"), instante(rs, "ultima_conexion"),
                (Integer) rs.getObject("pendientes_cola", Integer.class)));
    }

    /** Marca un equipo como rentado o propio. La renta del mes se recalcula con los rentados. */
    @Transactional
    public ConResultado<EmpresaDetalleDto> cambiarPropiedad(Long empresaId, Long dispositivoId, String propiedad, Long adminId) {
        uno(empresaId);
        tenantSession.fijar(empresaId);
        String antes = jdbc.query("SELECT propiedad FROM dispositivo WHERE dispositivo_id = ? AND tipo <> 'PERSONAL'",
                (rs, i) -> rs.getString(1), dispositivoId).stream().findFirst()
                .orElseThrow(() -> BusinessException.notFound("El equipo no existe."));
        jdbc.update("UPDATE dispositivo SET propiedad = ? WHERE dispositivo_id = ?", propiedad, dispositivoId);
        sincronizarCapturadas(empresaId);
        bitacora.registrar(null, "EQUIPO_PROPIEDAD", "dispositivo", dispositivoId,
                Map.of("propiedad", antes), Map.of("propiedad", propiedad, "adminConsola", adminId));
        return new ConResultado<>(detalle(empresaId),
                List.of("RENTA".equals(propiedad) ? "Equipo marcado como rentado." : "Equipo marcado como propio del cliente."));
    }

    /** "Ya revisé": el número capturado se iguala a los equipos rentados y deja de mostrarse el aviso. */
    @Transactional
    public ConResultado<EmpresaDetalleDto> confirmarEquipos(Long empresaId, Long adminId) {
        uno(empresaId);
        tenantSession.fijar(empresaId);
        sincronizarCapturadas(empresaId);
        bitacora.registrar(null, "EQUIPOS_CONFIRMADOS", "empresa", empresaId, null, Map.of("adminConsola", adminId));
        return new ConResultado<>(detalle(empresaId), List.of("Listo. La renta se calcula con los equipos rentados."));
    }

    /** Requiere la empresa fijada. */
    private void sincronizarCapturadas(Long empresaId) {
        jdbc.update("""
                UPDATE empresa_suscripcion
                SET tablets_renta = LEAST(50, (SELECT count(*) FROM dispositivo
                                               WHERE activo AND tipo <> 'PERSONAL' AND propiedad = 'RENTA'))::smallint
                WHERE empresa_id = ?
                """, empresaId);
    }

    /** Lo cobrado por mes en todas las empresas (para la tendencia del ingreso). */
    @Transactional(readOnly = true)
    public List<mx.com.checador.consola.dto.CobradoMesDto> cobradoPorMes(int meses) {
        return jdbc.query("SELECT mes, monto, pagos FROM consola_cobrado_por_mes(?)",
                (rs, i) -> new mx.com.checador.consola.dto.CobradoMesDto(rs.getString("mes"), rs.getBigDecimal("monto"),
                        rs.getLong("pagos")), meses);
    }

    /** Subdominios del propio sistema: ninguna empresa los puede usar. */
    private static final java.util.Set<String> RESERVADAS =
            java.util.Set.of("www", "consola", "contadores", "api", "app", "admin", "panel");

    @Transactional(readOnly = true)
    public boolean claveDisponible(String clave) {
        if (clave == null || !clave.matches("^[a-z0-9][a-z0-9-]{1,39}$") || RESERVADAS.contains(clave)) {
            return false;
        }
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT consola_clave_disponible(?)", Boolean.class, clave));
    }

    // -----------------------------------------------------------------
    // Alta
    // -----------------------------------------------------------------

    @Transactional
    public EmpresaCreadaDto crear(NuevaEmpresaRequest req, Long adminId) {
        String zona = vacioANull(req.zonaHoraria()) == null ? "America/Mexico_City" : req.zonaHoraria().trim();
        try {
            ZoneId.of(zona);
        } catch (DateTimeException e) {
            throw BusinessException.badRequest("La zona horaria no es válida.");
        }
        String correo = req.correoRh().trim().toLowerCase();
        if (!Boolean.TRUE.equals(jdbc.queryForObject("SELECT consola_correo_disponible(?)", Boolean.class, correo))) {
            throw BusinessException.conflict("Ese correo ya entra al panel de otra empresa. Usa otro.");
        }
        if (!claveDisponible(req.clave())) {
            throw BusinessException.conflict("Esa dirección ya la usa otra empresa. Elige otra.");
        }

        LocalDate hoy = LocalDate.now(ZoneId.of(zona));
        LocalDate pruebaHasta = req.diasPrueba() > 0 ? hoy.plusDays(req.diasPrueba()) : null;
        LocalDate primerCobro = req.primerCobro() != null ? req.primerCobro()
                : pruebaHasta != null ? pruebaHasta.plusDays(1)
                : hoy.withDayOfMonth(1).plusMonths(1);

        String temporal = UsuarioPanelService.contrasenaTemporal();
        Long empresaId;
        try {
            Map<String, Object> r = jdbc.queryForMap("""
                            SELECT o_empresa_id FROM consola_crear_empresa(?::text, ?::text, ?::text, ?::text, ?::text,
                                ?::text, ?::text, ?::text, ?::text, ?::text, ?::smallint, ?::text, ?::date, ?::date, ?::bigint)
                            """,
                    req.clave(), req.razonSocial().trim(), vacioANull(req.nombreComercial()), vacioANull(req.rfc()), zona,
                    req.sucursal().trim(), vacioANull(req.direccion()), correo, passwordEncoder.encode(temporal),
                    req.plan(), req.tablets().shortValue(), req.periodicidad(), pruebaHasta, primerCobro, adminId);
            empresaId = ((Number) r.get("o_empresa_id")).longValue();
        } catch (DataAccessException e) {
            String m = String.valueOf(e.getMostSpecificCause().getMessage());
            if (m.contains("CLAVE_OCUPADA")) {
                throw BusinessException.conflict("Esa dirección ya la usa otra empresa. Elige otra.");
            }
            if (m.contains("CORREO_OCUPADO")) {
                throw BusinessException.conflict("Ese correo ya entra al panel de otra empresa. Usa otro.");
            }
            throw e;
        }
        if (req.inicioOperacion() != null) {
            tenantSession.fijar(empresaId);
            jdbc.update("UPDATE empresa SET inicio_operacion = ?::date WHERE empresa_id = ?", req.inicioOperacion(), empresaId);
        }
        log.info("Consola: admin {} creó la empresa {} ({})", adminId, empresaId, req.clave());
        return new EmpresaCreadaDto(uno(empresaId), correo, temporal);
    }

    // -----------------------------------------------------------------
    // Plan y pagos
    // -----------------------------------------------------------------

    @Transactional
    public ConResultado<EmpresaDetalleDto> cambiarSuscripcion(Long empresaId, SuscripcionRequest req, Long adminId) {
        EmpresaConsolaDto antes = uno(empresaId);
        if (req.pruebaHasta() != null && req.pruebaHasta().isAfter(req.proximoCobro())) {
            throw BusinessException.badRequest("El próximo cobro debe ser después de que termine la prueba.");
        }
        tenantSession.fijar(empresaId);
        jdbc.update("""
                INSERT INTO empresa_suscripcion (empresa_id, plan, tablets_renta, periodicidad, prueba_hasta, proximo_cobro,
                                                 suspension_automatica, dias_gracia, notas)
                VALUES (?, ?, ?::smallint, ?, ?::date, ?::date, ?, ?::smallint, ?)
                ON CONFLICT (empresa_id) DO UPDATE SET
                    plan = EXCLUDED.plan, tablets_renta = EXCLUDED.tablets_renta, periodicidad = EXCLUDED.periodicidad,
                    prueba_hasta = EXCLUDED.prueba_hasta, proximo_cobro = EXCLUDED.proximo_cobro,
                    suspension_automatica = EXCLUDED.suspension_automatica, dias_gracia = EXCLUDED.dias_gracia,
                    notas = EXCLUDED.notas
                """, empresaId, req.plan(), (req.tablets() == null ? antes.tabletsCapturadas() : req.tablets()), req.periodicidad(), req.pruebaHasta(),
                req.proximoCobro(), req.suspensionAutomatica(), req.diasGracia().shortValue(), vacioANull(req.notas()));

        Map<String, Object> despues = new LinkedHashMap<>();
        despues.put("plan", req.plan());
        despues.put("equiposRentados", antes.tabletsRenta());
        despues.put("periodicidad", req.periodicidad());
        despues.put("proximoCobro", req.proximoCobro().toString());
        despues.put("pruebaHasta", req.pruebaHasta() == null ? null : req.pruebaHasta().toString());
        despues.put("suspensionAutomatica", req.suspensionAutomatica());
        despues.put("diasGracia", req.diasGracia());
        despues.put("adminConsola", adminId);
        bitacora.registrar(null, "SUSCRIPCION_CAMBIO", "empresa", empresaId,
                Map.of("plan", String.valueOf(antes.plan()), "tablets", antes.tabletsRenta()), despues);

        List<String> mensajes = new ArrayList<>();
        mensajes.add("Plan actualizado.");
        Integer limite = planes.limite(req.plan());
        if (limite != null && antes.empleados() > limite) {
            mensajes.add("Ojo: la empresa tiene " + antes.empleados() + " empleados activos y ese plan es hasta "
                    + limite + ". Te conviene el plan " + nombrePlan(planes.sugerido(antes.empleados())) + ".");
        }
        return new ConResultado<>(detalle(empresaId), mensajes);
    }

    @Transactional
    public ConResultado<EmpresaDetalleDto> registrarPago(Long empresaId, PagoRequest req, Long adminId) {
        EmpresaConsolaDto e = uno(empresaId);
        LocalDate hoy = hoy(e);
        if (req.fecha().isAfter(hoy.plusDays(1))) {
            throw BusinessException.badRequest("La fecha del pago no puede ser futura.");
        }
        boolean periodo = "MENSUALIDAD".equals(req.concepto()) || "ANUALIDAD".equals(req.concepto());
        if (periodo && e.plan() == null) {
            throw BusinessException.unprocessable("Primero asígnale un plan a la empresa.");
        }
        tenantSession.fijar(empresaId);

        LocalDate cubreHasta = null;
        List<String> mensajes = new ArrayList<>();
        mensajes.add("Pago registrado.");
        if (periodo) {
            cubreHasta = e.proximoCobro().plusMonths("ANUALIDAD".equals(req.concepto()) ? 12 : 1);
            jdbc.update("UPDATE empresa_suscripcion SET proximo_cobro = ?::date WHERE empresa_id = ?", cubreHasta, empresaId);
            mensajes.add("Próximo cobro: " + cubreHasta + ".");
        }
        jdbc.update("""
                INSERT INTO empresa_pago (empresa_id, fecha, monto, concepto, metodo, referencia, cubre_hasta, admin_id)
                VALUES (?, ?::date, ?, ?, ?, ?, ?::date, ?)
                """, empresaId, req.fecha(), req.monto(), req.concepto(), req.metodo(), vacioANull(req.referencia()),
                cubreHasta, adminId);

        // Si estaba suspendida por falta de pago y con este pago ya queda al corriente, se reactiva sola.
        if (!e.activo() && "FALTA_PAGO".equals(e.suspendidaMotivo()) && cubreHasta != null
                && !cubreHasta.plusDays(e.diasGracia()).isBefore(hoy)) {
            activar(empresaId, true);
            mensajes.add("La empresa estaba suspendida por falta de pago y ya se reactivó.");
        }

        Map<String, Object> despues = new LinkedHashMap<>();
        despues.put("fecha", req.fecha().toString());
        despues.put("monto", req.monto());
        despues.put("concepto", req.concepto());
        despues.put("metodo", req.metodo());
        despues.put("cubreHasta", cubreHasta == null ? null : cubreHasta.toString());
        despues.put("adminConsola", adminId);
        bitacora.registrar(null, "PAGO_REGISTRADO", "empresa", empresaId, null, despues);
        return new ConResultado<>(detalle(empresaId), mensajes);
    }

    // -----------------------------------------------------------------
    // Suspender / reactivar
    // -----------------------------------------------------------------

    /** Bloquea la entrada al panel y cierra las sesiones. Las tablets siguen checando; no se borra nada. */
    @Transactional
    public EmpresaDetalleDto suspender(Long empresaId, Long adminId) {
        EmpresaConsolaDto e = uno(empresaId);
        if (!e.activo()) {
            throw BusinessException.unprocessable("La empresa ya está suspendida.");
        }
        tenantSession.fijar(empresaId);
        jdbc.update("UPDATE empresa SET activo = false WHERE empresa_id = ?", empresaId);
        jdbc.update("UPDATE empresa_suscripcion SET suspendida_motivo = 'MANUAL', suspendida_en = now() WHERE empresa_id = ?",
                empresaId);
        revocarSesiones();
        bitacora.registrar(null, "EMPRESA_SUSPENDIDA", "empresa", empresaId, null, Map.of("adminConsola", adminId));
        return detalle(empresaId);
    }

    @Transactional
    public ConResultado<EmpresaDetalleDto> reactivar(Long empresaId, Long adminId) {
        EmpresaConsolaDto e = uno(empresaId);
        if (e.activo()) {
            throw BusinessException.unprocessable("La empresa ya está activa.");
        }
        tenantSession.fijar(empresaId);
        activar(empresaId, true);
        bitacora.registrar(null, "EMPRESA_REACTIVADA", "empresa", empresaId, null, Map.of("adminConsola", adminId));

        List<String> mensajes = new ArrayList<>();
        mensajes.add("Empresa reactivada.");
        LocalDate hoy = hoy(e);
        if (e.suspensionAutomatica() && e.proximoCobro() != null && e.proximoCobro().plusDays(e.diasGracia()).isBefore(hoy)
                && (e.pruebaHasta() == null || e.pruebaHasta().isBefore(hoy))) {
            mensajes.add("Sigue con el pago vencido: mañana se suspenderá sola si no registras el pago "
                    + "o cambias la fecha del próximo cobro.");
        }
        return new ConResultado<>(detalle(empresaId), mensajes);
    }

    // -----------------------------------------------------------------
    // Acceso de RH
    // -----------------------------------------------------------------

    /** Genera una contraseña temporal para el primer administrador de RH, lo desbloquea y cierra sus sesiones. */
    @Transactional
    public AccesoRhDto restablecerAccesoRh(Long empresaId, Long adminId) {
        uno(empresaId);
        tenantSession.fijar(empresaId);
        // El titular primero; si no hubiera, el administrador más antiguo.
        List<Map<String, Object>> filas = jdbc.queryForList("""
                SELECT u.usuario_id, u.correo FROM usuario u
                LEFT JOIN empresa em ON em.empresa_id = u.empresa_id
                WHERE u.rol = 'ADMIN_RH'
                ORDER BY (u.usuario_id = em.titular_usuario_id) DESC NULLS LAST, u.activo DESC, u.usuario_id LIMIT 1
                """);
        if (filas.isEmpty()) {
            throw BusinessException.unprocessable("La empresa no tiene ningún administrador.");
        }
        long usuarioId = ((Number) filas.get(0).get("usuario_id")).longValue();
        String correo = (String) filas.get(0).get("correo");
        String temporal = UsuarioPanelService.contrasenaTemporal();
        jdbc.update("""
                UPDATE usuario SET password_hash = ?, debe_cambiar_password = true, intentos_fallidos = 0,
                                   bloqueado_hasta = NULL, activo = true
                WHERE usuario_id = ?
                """, passwordEncoder.encode(temporal), usuarioId);
        jdbc.update("UPDATE refresh_token SET revocado_en = now() WHERE usuario_id = ? AND revocado_en IS NULL", usuarioId);
        bitacora.registrar(null, "USUARIO_RESTABLECIDO_CONSOLA", "usuario", usuarioId, null, Map.of("adminConsola", adminId));
        return new AccesoRhDto(correo, temporal);
    }

    // -----------------------------------------------------------------
    // Titular de la cuenta
    // -----------------------------------------------------------------

    /** Titular, transferencia pendiente, administradores y cambios de titular de la empresa ya fijada. */
    private TitularConsolaDto titularFijada() {
        Map<String, Object> e = jdbc.queryForMap("""
                SELECT t.usuario_id, t.correo, em.titular_desde, p.correo AS pendiente, em.titular_pendiente_desde
                FROM empresa em
                LEFT JOIN usuario t ON t.usuario_id = em.titular_usuario_id
                LEFT JOIN usuario p ON p.usuario_id = em.titular_pendiente_id
                """);
        List<TitularConsolaDto.Opcion> admins = jdbc.query("""
                SELECT usuario_id, correo FROM usuario WHERE rol = 'ADMIN_RH' AND activo ORDER BY lower(correo)
                """, (rs, i) -> new TitularConsolaDto.Opcion(rs.getLong("usuario_id"), rs.getString("correo")));
        List<TitularConsolaDto.Evento> historial = jdbc.query("""
                SELECT creado_en, accion, coalesce(despues::text, '') AS detalle
                FROM bitacora WHERE accion LIKE 'TITULAR\\_%' ORDER BY creado_en DESC LIMIT 20
                """, (rs, i) -> new TitularConsolaDto.Evento(instante(rs, "creado_en"), rs.getString("accion"),
                rs.getString("detalle")));
        Object id = e.get("usuario_id");
        return new TitularConsolaDto(id == null ? null : ((Number) id).longValue(), (String) e.get("correo"),
                aInstante(e.get("titular_desde")), (String) e.get("pendiente"), aInstante(e.get("titular_pendiente_desde")),
                admins, historial);
    }

    /** Para cuando el titular se fue sin transferir: queda en la bitácora de la empresa y en la actividad de la consola. */
    @Transactional
    public EmpresaDetalleDto reasignarTitular(Long empresaId, Long usuarioId, String motivo, Long adminId) {
        uno(empresaId);
        tenantSession.fijar(empresaId);
        List<Map<String, Object>> u = jdbc.queryForList(
                "SELECT correo FROM usuario WHERE usuario_id = ? AND rol = 'ADMIN_RH' AND activo", usuarioId);
        if (u.isEmpty()) {
            throw BusinessException.unprocessable("El titular tiene que ser un administrador activo de la empresa.");
        }
        String nuevo = (String) u.get(0).get("correo");
        String anterior = jdbc.queryForList("""
                SELECT t.correo FROM empresa em JOIN usuario t ON t.usuario_id = em.titular_usuario_id
                """, String.class).stream().findFirst().orElse("(sin titular)");
        jdbc.update("""
                UPDATE empresa SET titular_usuario_id = ?, titular_desde = now(),
                                   titular_pendiente_id = NULL, titular_pendiente_desde = NULL
                WHERE empresa_id = ?
                """, usuarioId, empresaId);
        bitacora.registrar(null, "TITULAR_REASIGNADO_CONSOLA", "empresa", empresaId, Map.of("titular", anterior),
                Map.of("titular", nuevo, "motivo", motivo.trim(), "adminConsola", adminId));
        return detalle(empresaId);
    }

    private static Instant aInstante(Object o) {
        if (o instanceof Timestamp t) {
            return t.toInstant();
        }
        if (o instanceof java.time.OffsetDateTime odt) {
            return odt.toInstant();
        }
        return o instanceof Instant i ? i : null;
    }

    // -----------------------------------------------------------------
    // Suspensión automática (la llama SuspensionJob una vez al día)
    // -----------------------------------------------------------------

    @Transactional
    public List<Long> suspenderVencidas() {
        LocalDate hoy = LocalDate.now(MX);
        List<Long> ids = jdbc.queryForList("SELECT o_empresa_id FROM consola_suspender_vencidas(?::date)", Long.class, hoy);
        for (Long id : ids) {
            tenantSession.fijar(id);
            revocarSesiones();
        }
        return ids;
    }

    // -----------------------------------------------------------------
    // Apoyo
    // -----------------------------------------------------------------

    public EmpresaConsolaDto uno(Long empresaId) {
        return jdbc.query("SELECT * FROM consola_empresas() WHERE empresa_id = ?", mapeador(), empresaId)
                .stream().findFirst()
                .orElseThrow(() -> BusinessException.notFound("La empresa no existe."));
    }

    /** Requiere la empresa ya fijada. */
    private void activar(Long empresaId, boolean activo) {
        jdbc.update("UPDATE empresa SET activo = ? WHERE empresa_id = ?", activo, empresaId);
        if (activo) {
            jdbc.update("UPDATE empresa_suscripcion SET suspendida_motivo = NULL, suspendida_en = NULL WHERE empresa_id = ?",
                    empresaId);
        }
    }

    /** Cierra todas las sesiones del panel de la empresa fijada (los tokens de acceso vencen solos en minutos). */
    private void revocarSesiones() {
        jdbc.update("UPDATE refresh_token SET revocado_en = now() WHERE revocado_en IS NULL");
    }

    private RowMapper<EmpresaConsolaDto> mapeador() {
        return (rs, i) -> mapear(rs);
    }

    private EmpresaConsolaDto mapear(ResultSet rs) throws SQLException {
        String zona = rs.getString("zona_horaria");
        String plan = rs.getString("plan");
        boolean activo = rs.getBoolean("activo");
        long empleados = rs.getLong("empleados");
        // La renta se cobra por los equipos activos marcados como rentados (V14).
        int tabletsCapturadas = rs.getObject("tablets_renta") == null ? 0 : rs.getInt("tablets_renta");
        int tabletsRenta = (int) rs.getLong("equipos_rentados");
        LocalDate prueba = rs.getObject("prueba_hasta", LocalDate.class);
        LocalDate proximo = rs.getObject("proximo_cobro", LocalDate.class);
        boolean auto = rs.getObject("suspension_automatica") == null || rs.getBoolean("suspension_automatica");
        int gracia = rs.getObject("dias_gracia") == null ? 15 : rs.getInt("dias_gracia");
        LocalDate hoy = LocalDate.now(zonaSegura(zona));

        Integer diasCobro = proximo == null ? null : (int) ChronoUnit.DAYS.between(hoy, proximo);
        String estado;
        if (!activo) {
            estado = "SUSPENDIDA";
        } else if (plan == null) {
            estado = "SIN_PLAN";
        } else if (prueba != null && !prueba.isBefore(hoy)) {
            estado = "EN_PRUEBA";
        } else if (diasCobro != null && diasCobro < 0) {
            estado = "VENCIDO";
        } else if (diasCobro != null && diasCobro <= DIAS_AVISO) {
            estado = "POR_VENCER";
        } else {
            estado = "AL_CORRIENTE";
        }

        LocalDate suspensionEl = null;
        if (activo && auto && plan != null && proximo != null) {
            suspensionEl = proximo.plusDays(gracia + 1L);
            if (prueba != null && !prueba.isBefore(suspensionEl)) {
                suspensionEl = prueba.plusDays(1);
            }
        }

        BigDecimal mensualidad = planes.mensualidad(plan, empleados);
        BigDecimal renta = plan == null ? BigDecimal.ZERO : planes.rentaTablets(tabletsRenta);
        String clave = rs.getString("clave");
        String comercial = rs.getString("nombre_comercial");
        String razon = rs.getString("razon_social");

        return new EmpresaConsolaDto(
                rs.getLong("empresa_id"), clave, props.direccionPanel(clave),
                comercial != null && !comercial.isBlank() ? comercial : razon, razon, comercial, rs.getString("rfc"),
                zona, activo, instante(rs, "creado_en"),
                plan, tabletsRenta, rs.getString("periodicidad"), prueba, proximo, auto, gracia,
                rs.getString("suspendida_motivo"), instante(rs, "suspendida_en"),
                empleados, planes.limite(plan), rs.getLong("sucursales"), rs.getLong("tablets"),
                instante(rs, "tablet_ultima_conexion"), rs.getObject("ultimo_pago", LocalDate.class),
                rs.getString("admin_correo"),
                mensualidad, renta, mensualidad.add(renta), estado, diasCobro, suspensionEl,
                rs.getLong("equipos_propios"), tabletsCapturadas);
    }

    private static LocalDate hoy(EmpresaConsolaDto e) {
        return LocalDate.now(zonaSegura(e.zonaHoraria()));
    }

    private static ZoneId zonaSegura(String zona) {
        try {
            return zona == null ? MX : ZoneId.of(zona);
        } catch (DateTimeException e) {
            return MX;
        }
    }

    private static Instant instante(ResultSet rs, String columna) throws SQLException {
        Timestamp t = rs.getTimestamp(columna);
        return t == null ? null : t.toInstant();
    }

    private static String vacioANull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String nombrePlan(String plan) {
        return switch (plan) {
            case "BASICO" -> "Básico";
            case "NEGOCIO" -> "Negocio";
            case "PYME" -> "Pyme";
            default -> "Empresa";
        };
    }
}
