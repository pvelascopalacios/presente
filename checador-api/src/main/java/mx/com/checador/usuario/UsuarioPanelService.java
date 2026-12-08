package mx.com.checador.usuario;

import lombok.RequiredArgsConstructor;
import mx.com.checador.aviso.AvisoService;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.auth.RefreshTokenRepository;
import mx.com.checador.domain.empleado.Empleado;
import mx.com.checador.domain.empleado.EmpleadoRepository;
import mx.com.checador.domain.seguridad.Rol;
import mx.com.checador.domain.seguridad.Usuario;
import mx.com.checador.domain.seguridad.UsuarioRepository;
import mx.com.checador.domain.seguridad.Permiso;
import mx.com.checador.security.AccesoUsuario;
import mx.com.checador.security.AccesoUsuarioRepository;
import mx.com.checador.security.CurrentUserService;
import mx.com.checador.tenant.TenantContext;
import mx.com.checador.usuario.dto.ContrasenaTemporalDto;
import mx.com.checador.usuario.dto.TitularDto;
import mx.com.checador.usuario.dto.UsuarioPanelDto;
import mx.com.checador.usuario.dto.UsuarioRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.sql.Array;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Objects;

/**
 * Usuarios del panel (ADMIN_RH y JEFE_AREA). Los de rol EMPLEADO llegarán con el portal del empleado.
 * Reglas: siempre queda al menos un ADMIN_RH activo y nadie se desactiva ni se quita el rol a sí mismo.
 * Titular de la cuenta: nadie lo desactiva ni le cambia rol, datos o contraseña; solo él desactiva o quita el rol a
 * otros administradores, y transfiere la titularidad (el otro administrador la acepta).
 */
@Service
@RequiredArgsConstructor
public class UsuarioPanelService {

    /** Palabras cortas y sin acentos: la contraseña temporal se dicta o se escribe a mano sin errores. */
    private static final String[] PALABRAS = {
            "Pino", "Mesa", "Rio", "Sol", "Luna", "Nube", "Roca", "Mar", "Lago", "Cielo", "Flor", "Hoja",
            "Faro", "Puma", "Lobo", "Oso", "Gato", "Pato", "Toro", "Mango", "Coco", "Limon", "Pera", "Uva",
            "Cafe", "Cacao", "Maiz", "Trigo", "Barco", "Tren", "Avion", "Llave", "Reloj", "Libro", "Lapiz", "Silla",
            "Puerta", "Torre", "Puente", "Plaza", "Valle", "Monte", "Selva", "Playa", "Arena", "Brisa", "Trueno", "Nieve",
            "Fuego", "Agua", "Piedra", "Cobre", "Plata", "Jade", "Ambar", "Coral", "Perla", "Mapa", "Norte", "Sur",
            "Ruta", "Viento", "Tierra", "Canto"};

    private static final SecureRandom AZAR = new SecureRandom();

    private final JdbcTemplate jdbc;
    private final UsuarioRepository usuarios;
    private final EmpleadoRepository empleados;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder passwordEncoder;
    private final BitacoraService bitacora;
    private final CurrentUserService currentUser;
    private final AccesoUsuarioRepository accesos;
    private final AvisoService avisos;

    private static final String CONSULTA = """
            SELECT u.usuario_id, u.correo, u.rol, u.empleado_id, u.activo, u.bloqueado_hasta,
                   u.debe_cambiar_password, u.ultimo_acceso, u.creado_en, u.actualizado_en,
                   e.numero_empleado,
                   NULLIF(concat_ws(' ', e.nombre, e.apellido_paterno, e.apellido_materno), '') AS empleado,
                   u.plantilla, u.permisos, u.alcance, u.sucursales,
                   COALESCE((SELECT array_agg(s.nombre ORDER BY s.nombre) FROM sucursal s
                             WHERE s.sucursal_id = ANY (u.sucursales)), '{}') AS sucursales_nombres,
                   COALESCE((SELECT array_agg(a.nombre ORDER BY a.nombre) FROM area a
                             WHERE a.jefe_empleado_id = u.empleado_id AND a.activo), '{}') AS areas,
                   CASE
                     WHEN u.rol = 'ADMIN_RH' OR u.alcance = 'TODO' THEN
                       (SELECT count(*) FROM empleado x WHERE x.activo AND x.empleado_id IS DISTINCT FROM u.empleado_id)
                     WHEN u.alcance = 'SUCURSALES' THEN
                       (SELECT count(*) FROM empleado x WHERE x.activo AND x.sucursal_id = ANY (u.sucursales)
                          AND x.empleado_id IS DISTINCT FROM u.empleado_id)
                     ELSE
                       (SELECT count(*) FROM empleado x
                          LEFT JOIN area a ON a.area_id = x.area_id AND a.empresa_id = x.empresa_id
                         WHERE x.activo AND (x.jefe_id = u.empleado_id OR a.jefe_empleado_id = u.empleado_id)
                           AND x.empleado_id <> u.empleado_id)
                   END AS personas,
                   coalesce(u.usuario_id = em.titular_usuario_id, false) AS titular,
                   coalesce(u.usuario_id = em.titular_pendiente_id, false) AS titular_pendiente
            FROM usuario u
            JOIN empresa em ON em.empresa_id = u.empresa_id
            LEFT JOIN empleado e ON e.empresa_id = u.empresa_id AND e.empleado_id = u.empleado_id
            WHERE u.rol IN ('ADMIN_RH', 'JEFE_AREA')
            """;

    @Transactional(readOnly = true)
    public List<UsuarioPanelDto> listar() {
        Long yo = currentUser.requerido().usuarioId();
        return jdbc.query(CONSULTA + " ORDER BY u.activo DESC, u.rol, lower(u.correo)", mapeador(yo));
    }

    @Transactional(readOnly = true)
    public UsuarioPanelDto uno(Long id) {
        Long yo = currentUser.requerido().usuarioId();
        return jdbc.query(CONSULTA + " AND u.usuario_id = ?", mapeador(yo), id).stream().findFirst()
                .orElseThrow(() -> BusinessException.notFound("El usuario no existe."));
    }

    @Transactional
    public ContrasenaTemporalDto crear(UsuarioRequest req) {
        validarRol(req.rol());
        String correo = normalizar(req.correo());
        validarCorreoLibre(correo, null);
        Acceso acceso = acceso(req);
        Long empleadoId = validarEmpleado(req.rol(), acceso.alcance(), req.empleadoId(), null);

        String temporal = contrasenaTemporal();
        Usuario u = new Usuario();
        u.setEmpresaId(currentUser.requerido().empresaId());
        u.setCorreo(correo);
        u.setRol(req.rol());
        u.setEmpleadoId(empleadoId);
        u.setPasswordHash(passwordEncoder.encode(temporal));
        u.setDebeCambiarPassword(true);
        u.setActivo(true);
        usuarios.saveAndFlush(u);
        accesos.guardar(u.getUsuarioId(), acceso.plantilla(), acceso.permisos(), acceso.alcance(), acceso.sucursales());

        bitacora.registrar("USUARIO_ALTA", "usuario", u.getUsuarioId(), null, resumen(u, acceso));
        return new ContrasenaTemporalDto(uno(u.getUsuarioId()), temporal);
    }

    @Transactional
    public UsuarioPanelDto actualizar(Long id, UsuarioRequest req) {
        validarRol(req.rol());
        Usuario u = cargar(id);
        Map<String, Object> antes = resumen(u, accesoActual(u));
        boolean soyYo = esYo(u);

        if (soyYo && u.getRol() != req.rol()) {
            throw BusinessException.unprocessable("No puedes cambiar tu propio rol. Pídeselo a otro administrador.");
        }
        if (esTitular(u) && !soyYo) {
            throw BusinessException.forbidden("Es la cuenta del titular: solo esa persona puede cambiar sus datos.");
        }
        if (u.getRol() == Rol.ADMIN_RH && req.rol() != Rol.ADMIN_RH) {
            exigirSerTitular("quitarle el rol a un administrador");
            if (Boolean.TRUE.equals(u.getActivo())) {
                exigirOtroAdmin();
            }
        }
        String correo = normalizar(req.correo());
        if (!correo.equalsIgnoreCase(u.getCorreo())) {
            validarCorreoLibre(correo, u.getUsuarioId());
        }
        Acceso acceso = acceso(req);
        Long empleadoId = validarEmpleado(req.rol(), acceso.alcance(), req.empleadoId(), u.getUsuarioId());

        boolean cambiaAcceso = u.getRol() != req.rol() || !correo.equalsIgnoreCase(u.getCorreo());
        u.setCorreo(correo);
        u.setRol(req.rol());
        u.setEmpleadoId(empleadoId);
        usuarios.saveAndFlush(u);
        accesos.guardar(u.getUsuarioId(), acceso.plantilla(), acceso.permisos(), acceso.alcance(), acceso.sucursales());
        if (cambiaAcceso && !soyYo) {
            // Con otro rol o correo debe volver a entrar.
            refreshTokens.revocarTodos(u.getUsuarioId(), Instant.now());
        }
        if (req.rol() != Rol.ADMIN_RH) {
            cancelarSiPendiente(u.getUsuarioId());
        }
        Map<String, Object> despues = resumen(u, acceso);
        String accion = antes.get("permisos").equals(despues.get("permisos")) && antes.get("alcance").equals(despues.get("alcance"))
                && antes.get("sucursales").equals(despues.get("sucursales")) ? "USUARIO_CAMBIO" : "USUARIO_PERMISOS";
        bitacora.registrar(accion, "usuario", u.getUsuarioId(), antes, despues);
        return uno(u.getUsuarioId());
    }

    /** Genera otra contraseña temporal, quita el bloqueo y cierra sus sesiones. */
    @Transactional
    public ContrasenaTemporalDto restablecer(Long id) {
        Usuario u = cargar(id);
        if (esYo(u)) {
            throw BusinessException.unprocessable("Para tu propia cuenta usa \"Cambiar mi contraseña\".");
        }
        if (esTitular(u)) {
            throw BusinessException.forbidden(
                    "Es la cuenta del titular: su contraseña solo la puede restablecer el soporte de Presente.");
        }
        if (!Boolean.TRUE.equals(u.getActivo())) {
            throw BusinessException.unprocessable("Reactiva al usuario antes de restablecer su contraseña.");
        }
        String temporal = contrasenaTemporal();
        u.setPasswordHash(passwordEncoder.encode(temporal));
        u.setDebeCambiarPassword(true);
        u.setIntentosFallidos((short) 0);
        u.setBloqueadoHasta(null);
        usuarios.saveAndFlush(u);
        refreshTokens.revocarTodos(u.getUsuarioId(), Instant.now());
        bitacora.registrar("USUARIO_PASSWORD_RESTABLECIDA", "usuario", u.getUsuarioId(), null, Map.of("correo", u.getCorreo()));
        return new ContrasenaTemporalDto(uno(u.getUsuarioId()), temporal);
    }

    @Transactional
    public UsuarioPanelDto desbloquear(Long id) {
        Usuario u = cargar(id);
        if (u.getBloqueadoHasta() == null || u.getBloqueadoHasta().isBefore(Instant.now())) {
            throw BusinessException.conflict("El usuario no está bloqueado.");
        }
        u.setBloqueadoHasta(null);
        u.setIntentosFallidos((short) 0);
        usuarios.saveAndFlush(u);
        bitacora.registrar("USUARIO_DESBLOQUEO", "usuario", u.getUsuarioId(), null, Map.of("correo", u.getCorreo()));
        return uno(u.getUsuarioId());
    }

    @Transactional
    public UsuarioPanelDto cambiarEstado(Long id, boolean activo) {
        Usuario u = cargar(id);
        if (Boolean.valueOf(activo).equals(u.getActivo())) {
            return uno(u.getUsuarioId());
        }
        if (!activo) {
            if (esYo(u)) {
                throw BusinessException.unprocessable("No puedes desactivar tu propia cuenta.");
            }
            if (esTitular(u)) {
                throw BusinessException.forbidden("Es la cuenta del titular: no se puede desactivar. "
                        + "Primero tiene que transferir la titularidad.");
            }
            if (u.getRol() == Rol.ADMIN_RH) {
                exigirSerTitular("desactivar a un administrador");
                exigirOtroAdmin();
            }
            cancelarSiPendiente(u.getUsuarioId());
        } else if (u.getEmpleadoId() != null) {
            empleados.findById(u.getEmpleadoId()).filter(e -> Boolean.TRUE.equals(e.getActivo()))
                    .orElseThrow(() -> BusinessException.unprocessable(
                            "El empleado ligado a este usuario está dado de baja. Reactívalo primero o liga otro empleado."));
        }
        u.setActivo(activo);
        if (activo) {
            u.setIntentosFallidos((short) 0);
            u.setBloqueadoHasta(null);
        }
        usuarios.saveAndFlush(u);
        if (!activo) {
            refreshTokens.revocarTodos(u.getUsuarioId(), Instant.now());
        }
        bitacora.registrar(activo ? "USUARIO_REACTIVADO" : "USUARIO_DESACTIVADO", "usuario", u.getUsuarioId(),
                null, Map.of("correo", u.getCorreo()));
        return uno(u.getUsuarioId());
    }

    // ------------------------------------------------------------------ titular de la cuenta

    private record Titular(Long titularId, Instant desde, Long pendienteId, Instant pendienteDesde) {
    }

    private Titular titularActual() {
        return jdbc.queryForObject("""
                SELECT titular_usuario_id, titular_desde, titular_pendiente_id, titular_pendiente_desde
                FROM empresa WHERE empresa_id = ?
                """, (rs, i) -> new Titular(rs.getObject("titular_usuario_id", Long.class),
                instante(rs.getTimestamp("titular_desde")), rs.getObject("titular_pendiente_id", Long.class),
                instante(rs.getTimestamp("titular_pendiente_desde"))), TenantContext.require());
    }

    @Transactional(readOnly = true)
    public TitularDto titular() {
        Long yo = currentUser.requerido().usuarioId();
        Titular t = titularActual();
        return new TitularDto(t.titularId(), correoDe(t.titularId()), t.desde(), t.pendienteId(),
                correoDe(t.pendienteId()), t.pendienteDesde(), Objects.equals(yo, t.titularId()),
                Objects.equals(yo, t.pendienteId()));
    }

    /** El titular elige a otro administrador activo; la titularidad cambia hasta que esa persona acepta. */
    @Transactional
    public TitularDto transferir(Long usuarioId, String password) {
        Usuario yo = cargar(currentUser.requerido().usuarioId());
        Titular t = titularActual();
        if (!Objects.equals(yo.getUsuarioId(), t.titularId())) {
            throw BusinessException.forbidden("Solo el titular de la cuenta puede transferir la titularidad.");
        }
        if (!passwordEncoder.matches(password, yo.getPasswordHash())) {
            throw BusinessException.unprocessable("La contraseña no es correcta.");
        }
        if (Objects.equals(usuarioId, yo.getUsuarioId())) {
            throw BusinessException.badRequest("Elige a otro administrador.");
        }
        Usuario otro = cargar(usuarioId);
        if (otro.getRol() != Rol.ADMIN_RH || !Boolean.TRUE.equals(otro.getActivo())) {
            throw BusinessException.unprocessable("La titularidad solo se puede pasar a un administrador activo.");
        }
        jdbc.update("UPDATE empresa SET titular_pendiente_id = ?, titular_pendiente_desde = now() WHERE empresa_id = ?",
                otro.getUsuarioId(), TenantContext.require());
        bitacora.registrar("TITULAR_TRANSFERENCIA_SOLICITADA", "empresa", TenantContext.require(),
                Map.of("titular", yo.getCorreo()), Map.of("propuesto", otro.getCorreo()));
        avisos.avisarTransferencia(otro.getUsuarioId(), yo.getCorreo());
        return titular();
    }

    @Transactional
    public TitularDto cancelarTransferencia() {
        Long yo = currentUser.requerido().usuarioId();
        Titular t = titularActual();
        if (!Objects.equals(yo, t.titularId())) {
            throw BusinessException.forbidden("Solo el titular de la cuenta puede cancelar la transferencia.");
        }
        if (t.pendienteId() != null) {
            String propuesto = correoDe(t.pendienteId());
            limpiarPendiente();
            bitacora.registrar("TITULAR_TRANSFERENCIA_CANCELADA", "empresa", TenantContext.require(), null,
                    Map.of("propuesto", String.valueOf(propuesto)));
        }
        return titular();
    }

    /** Quien recibió la solicitud la acepta (pasa a ser titular) o la rechaza. */
    @Transactional
    public TitularDto responderTransferencia(boolean acepta) {
        Usuario yo = cargar(currentUser.requerido().usuarioId());
        Titular t = titularActual();
        if (!Objects.equals(yo.getUsuarioId(), t.pendienteId())) {
            throw BusinessException.conflict("No tienes ninguna transferencia de titularidad pendiente.");
        }
        String anterior = correoDe(t.titularId());
        if (acepta) {
            if (yo.getRol() != Rol.ADMIN_RH || !Boolean.TRUE.equals(yo.getActivo())) {
                throw BusinessException.unprocessable("Solo un administrador activo puede ser titular.");
            }
            jdbc.update("""
                    UPDATE empresa SET titular_usuario_id = ?, titular_desde = now(),
                                       titular_pendiente_id = NULL, titular_pendiente_desde = NULL
                    WHERE empresa_id = ?
                    """, yo.getUsuarioId(), TenantContext.require());
            bitacora.registrar("TITULAR_TRANSFERIDO", "empresa", TenantContext.require(),
                    Map.of("titular", String.valueOf(anterior)), Map.of("titular", yo.getCorreo()));
        } else {
            limpiarPendiente();
            bitacora.registrar("TITULAR_TRANSFERENCIA_RECHAZADA", "empresa", TenantContext.require(), null,
                    Map.of("propuesto", yo.getCorreo()));
        }
        return titular();
    }

    private void limpiarPendiente() {
        jdbc.update("UPDATE empresa SET titular_pendiente_id = NULL, titular_pendiente_desde = NULL WHERE empresa_id = ?",
                TenantContext.require());
    }

    /** Si a quien se le ofreció la titularidad deja de ser administrador activo, la solicitud se cae. */
    private void cancelarSiPendiente(Long usuarioId) {
        if (Objects.equals(titularActual().pendienteId(), usuarioId)) {
            limpiarPendiente();
            bitacora.registrar("TITULAR_TRANSFERENCIA_CANCELADA", "empresa", TenantContext.require(), null,
                    Map.of("motivo", "El usuario propuesto dejó de ser administrador activo."));
        }
    }

    private boolean esTitular(Usuario u) {
        return Objects.equals(titularActual().titularId(), u.getUsuarioId());
    }

    /** Con titular definido, ciertas acciones sobre administradores solo las hace esa persona. */
    private void exigirSerTitular(String accion) {
        Long titular = titularActual().titularId();
        if (titular != null && !Objects.equals(titular, currentUser.requerido().usuarioId())) {
            throw BusinessException.forbidden("Solo el titular de la cuenta puede " + accion + ".");
        }
    }

    private String correoDe(Long usuarioId) {
        if (usuarioId == null) {
            return null;
        }
        return jdbc.queryForList("SELECT correo FROM usuario WHERE usuario_id = ?", String.class, usuarioId)
                .stream().findFirst().orElse(null);
    }

    // ------------------------------------------------------------------

    private Usuario cargar(Long id) {
        return usuarios.findById(id)
                .filter(u -> u.getRol() == Rol.ADMIN_RH || u.getRol() == Rol.JEFE_AREA)
                .orElseThrow(() -> BusinessException.notFound("El usuario no existe."));
    }

    private boolean esYo(Usuario u) {
        return Objects.equals(u.getUsuarioId(), currentUser.requerido().usuarioId());
    }

    private static void validarRol(Rol rol) {
        if (rol != Rol.ADMIN_RH && rol != Rol.JEFE_AREA) {
            throw BusinessException.badRequest("El rol debe ser administrador o usuario con permisos.");
        }
    }

    private void exigirOtroAdmin() {
        if (usuarios.countByRolAndActivoTrue(Rol.ADMIN_RH) <= 1) {
            throw BusinessException.unprocessable("Debe quedar al menos un administrador activo.");
        }
    }

    private static String normalizar(String correo) {
        return correo.trim().toLowerCase(Locale.ROOT);
    }

    /** El correo es único en todo el sistema (todas las empresas): se revisa con la función del login. */
    private void validarCorreoLibre(String correo, Long usuarioId) {
        List<Long> ids = jdbc.queryForList("SELECT usuario_id FROM auth_usuario_por_correo(?)", Long.class, correo);
        if (ids.stream().anyMatch(x -> !Objects.equals(x, usuarioId))) {
            throw BusinessException.conflict("Ese correo ya lo usa otra cuenta.");
        }
    }

    /** Devuelve el empleado a ligar (o null). Obligatorio si ve "las áreas que dirige". */
    private Long validarEmpleado(Rol rol, String alcance, Long empleadoId, Long usuarioId) {
        if (empleadoId == null) {
            if (rol == Rol.JEFE_AREA && AccesoUsuario.AREAS.equals(alcance)) {
                throw BusinessException.badRequest("Elige su empleado: verá a la gente de las áreas que ese empleado dirige.");
            }
            return null;
        }
        Empleado e = empleados.findById(empleadoId)
                .filter(x -> Boolean.TRUE.equals(x.getActivo()))
                .orElseThrow(() -> BusinessException.badRequest("El empleado no existe o está dado de baja."));
        usuarios.findByEmpleadoId(e.getEmpleadoId())
                .filter(otro -> !Objects.equals(otro.getUsuarioId(), usuarioId))
                .ifPresent(otro -> {
                    throw BusinessException.conflict("Ese empleado ya tiene la cuenta " + otro.getCorreo() + ".");
                });
        return e.getEmpleadoId();
    }

    /** También la usa la consola al crear una empresa o restablecer el acceso de su RH. */
    public static String contrasenaTemporal() {
        String a = PALABRAS[AZAR.nextInt(PALABRAS.length)];
        String b;
        do {
            b = PALABRAS[AZAR.nextInt(PALABRAS.length)];
        } while (b.equals(a));
        return a + "-" + b + "-" + (1000 + AZAR.nextInt(9000));
    }

    private static Map<String, Object> resumen(Usuario u, Acceso a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("correo", u.getCorreo());
        m.put("rol", u.getRol().name());
        m.put("empleadoId", u.getEmpleadoId());
        m.put("plantilla", a.plantilla());
        m.put("permisos", a.permisos().stream().map(Enum::name).sorted().toList());
        m.put("alcance", a.alcance());
        m.put("sucursales", a.sucursales().stream().sorted().toList());
        return m;
    }

    // ------------------------------------------------------------------ permisos y alcance

    private record Acceso(String plantilla, Set<Permiso> permisos, String alcance, List<Long> sucursales) {
    }

    private Acceso accesoActual(Usuario u) {
        return accesos.buscar(u.getUsuarioId())
                .map(a -> new Acceso(a.plantilla(), a.permisos(), a.alcance(), a.sucursales()))
                .orElse(new Acceso(null, Set.of(), AccesoUsuario.TODO, List.of()));
    }

    /** Valida y arma permisos y alcance. El administrador de RH puede todo y ve a toda la empresa. */
    private Acceso acceso(UsuarioRequest req) {
        if (req.rol() == Rol.ADMIN_RH) {
            return new Acceso("ADMINISTRADOR", EnumSet.noneOf(Permiso.class), AccesoUsuario.TODO, List.of());
        }
        String plantilla = req.plantilla() == null || req.plantilla().isBlank() ? "JEFE_AREA" : req.plantilla().trim();
        if (!Permiso.NOMBRES_PLANTILLA.contains(plantilla)) {
            throw BusinessException.badRequest("La plantilla no es válida.");
        }
        Set<Permiso> permisos;
        if ("PERSONALIZADO".equals(plantilla)) {
            permisos = EnumSet.noneOf(Permiso.class);
            for (String p : req.permisos() == null ? List.<String>of() : req.permisos()) {
                try {
                    permisos.add(Permiso.valueOf(p));
                } catch (IllegalArgumentException e) {
                    throw BusinessException.badRequest("Permiso no válido: " + p + ".");
                }
            }
            permisos = Permiso.completar(permisos);
            // Si quedó igual a una plantilla, se guarda con ese nombre.
            for (Map.Entry<String, Set<Permiso>> en : Permiso.PLANTILLAS.entrySet()) {
                if (en.getValue().equals(permisos)) {
                    plantilla = en.getKey();
                }
            }
        } else {
            permisos = Permiso.PLANTILLAS.get(plantilla);
        }
        if (permisos.isEmpty()) {
            throw BusinessException.badRequest("Elige al menos un permiso.");
        }

        String alcance = req.alcance() == null || req.alcance().isBlank() ? AccesoUsuario.AREAS : req.alcance().trim();
        List<Long> sucursales = List.of();
        switch (alcance) {
            case AccesoUsuario.TODO, AccesoUsuario.AREAS -> {
            }
            case AccesoUsuario.SUCURSALES -> {
                sucursales = req.sucursales() == null ? List.of() : req.sucursales().stream().distinct().sorted().toList();
                if (sucursales.isEmpty()) {
                    throw BusinessException.badRequest("Elige al menos una sucursal.");
                }
                Integer existen = jdbc.queryForObject("SELECT count(*) FROM sucursal WHERE sucursal_id = ANY (?::bigint[])",
                        Integer.class, "{" + String.join(",", sucursales.stream().map(String::valueOf).toList()) + "}");
                if (existen == null || existen != sucursales.size()) {
                    throw BusinessException.badRequest("Alguna de las sucursales no existe.");
                }
            }
            default -> throw BusinessException.badRequest("Elige a quién ve: sus áreas, ciertas sucursales o toda la empresa.");
        }
        return new Acceso(plantilla, permisos, alcance, sucursales);
    }

    private static RowMapper<UsuarioPanelDto> mapeador(Long yo) {
        return (rs, i) -> {
            Array arr = rs.getArray("areas");
            List<String> areas = arr == null ? List.of() : Arrays.asList((String[]) arr.getArray());
            Long id = rs.getLong("usuario_id");
            return new UsuarioPanelDto(
                    id,
                    rs.getString("correo"),
                    Rol.valueOf(rs.getString("rol")),
                    rs.getObject("empleado_id", Long.class),
                    rs.getString("empleado"),
                    rs.getString("numero_empleado"),
                    areas,
                    rs.getInt("personas"),
                    rs.getBoolean("activo"),
                    instante(rs.getTimestamp("bloqueado_hasta")),
                    rs.getBoolean("debe_cambiar_password"),
                    instante(rs.getTimestamp("ultimo_acceso")),
                    instante(rs.getTimestamp("creado_en")),
                    instante(rs.getTimestamp("actualizado_en")),
                    Objects.equals(id, yo),
                    rs.getString("plantilla"),
                    textos(rs.getArray("permisos")),
                    rs.getString("alcance"),
                    numeros(rs.getArray("sucursales")),
                    textos(rs.getArray("sucursales_nombres")),
                    rs.getBoolean("titular"),
                    rs.getBoolean("titular_pendiente"));
        };
    }

    private static List<String> textos(Array a) throws java.sql.SQLException {
        return a == null ? List.of() : Arrays.asList((String[]) a.getArray());
    }

    private static List<Long> numeros(Array a) throws java.sql.SQLException {
        return a == null ? List.of() : Arrays.stream((Object[]) a.getArray()).map(x -> ((Number) x).longValue()).toList();
    }

    private static Instant instante(Timestamp t) {
        return t == null ? null : t.toInstant();
    }
}
