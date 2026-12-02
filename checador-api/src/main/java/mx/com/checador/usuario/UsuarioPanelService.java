package mx.com.checador.usuario;

import lombok.RequiredArgsConstructor;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.auth.RefreshTokenRepository;
import mx.com.checador.domain.empleado.Empleado;
import mx.com.checador.domain.empleado.EmpleadoRepository;
import mx.com.checador.domain.seguridad.Rol;
import mx.com.checador.domain.seguridad.Usuario;
import mx.com.checador.domain.seguridad.UsuarioRepository;
import mx.com.checador.security.CurrentUserService;
import mx.com.checador.usuario.dto.ContrasenaTemporalDto;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Usuarios del panel (ADMIN_RH y JEFE_AREA). Los de rol EMPLEADO llegarán con el portal del empleado.
 * Reglas: siempre queda al menos un ADMIN_RH activo y nadie se desactiva ni se quita el rol a sí mismo.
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

    private static final String CONSULTA = """
            SELECT u.usuario_id, u.correo, u.rol, u.empleado_id, u.activo, u.bloqueado_hasta,
                   u.debe_cambiar_password, u.ultimo_acceso, u.creado_en, u.actualizado_en,
                   e.numero_empleado,
                   NULLIF(concat_ws(' ', e.nombre, e.apellido_paterno, e.apellido_materno), '') AS empleado,
                   COALESCE((SELECT array_agg(a.nombre ORDER BY a.nombre) FROM area a
                             WHERE a.jefe_empleado_id = u.empleado_id AND a.activo), '{}') AS areas,
                   (SELECT count(*) FROM empleado x
                     JOIN area a ON a.area_id = x.area_id AND a.empresa_id = x.empresa_id
                    WHERE a.jefe_empleado_id = u.empleado_id AND a.activo AND x.activo
                      AND x.empleado_id <> u.empleado_id) AS personas
            FROM usuario u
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
        Long empleadoId = validarEmpleado(req.rol(), req.empleadoId(), null);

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

        bitacora.registrar("USUARIO_ALTA", "usuario", u.getUsuarioId(), null, resumen(u));
        return new ContrasenaTemporalDto(uno(u.getUsuarioId()), temporal);
    }

    @Transactional
    public UsuarioPanelDto actualizar(Long id, UsuarioRequest req) {
        validarRol(req.rol());
        Usuario u = cargar(id);
        Map<String, Object> antes = resumen(u);
        boolean soyYo = esYo(u);

        if (soyYo && u.getRol() != req.rol()) {
            throw BusinessException.unprocessable("No puedes cambiar tu propio rol. Pídeselo a otro administrador de RH.");
        }
        if (u.getRol() == Rol.ADMIN_RH && req.rol() != Rol.ADMIN_RH && Boolean.TRUE.equals(u.getActivo())) {
            exigirOtroAdmin();
        }
        String correo = normalizar(req.correo());
        if (!correo.equalsIgnoreCase(u.getCorreo())) {
            validarCorreoLibre(correo, u.getUsuarioId());
        }
        Long empleadoId = validarEmpleado(req.rol(), req.empleadoId(), u.getUsuarioId());

        boolean cambiaAcceso = u.getRol() != req.rol() || !correo.equalsIgnoreCase(u.getCorreo());
        u.setCorreo(correo);
        u.setRol(req.rol());
        u.setEmpleadoId(empleadoId);
        usuarios.saveAndFlush(u);
        if (cambiaAcceso && !soyYo) {
            // Con otro rol o correo debe volver a entrar.
            refreshTokens.revocarTodos(u.getUsuarioId(), Instant.now());
        }
        bitacora.registrar("USUARIO_CAMBIO", "usuario", u.getUsuarioId(), antes, resumen(u));
        return uno(u.getUsuarioId());
    }

    /** Genera otra contraseña temporal, quita el bloqueo y cierra sus sesiones. */
    @Transactional
    public ContrasenaTemporalDto restablecer(Long id) {
        Usuario u = cargar(id);
        if (esYo(u)) {
            throw BusinessException.unprocessable("Para tu propia cuenta usa \"Cambiar mi contraseña\".");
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
            if (u.getRol() == Rol.ADMIN_RH) {
                exigirOtroAdmin();
            }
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
            throw BusinessException.badRequest("El rol debe ser administrador de RH o jefe de área.");
        }
    }

    private void exigirOtroAdmin() {
        if (usuarios.countByRolAndActivoTrue(Rol.ADMIN_RH) <= 1) {
            throw BusinessException.unprocessable("Debe quedar al menos un administrador de RH activo.");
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

    /** Devuelve el empleado a ligar (o null). Jefe de área: obligatorio. */
    private Long validarEmpleado(Rol rol, Long empleadoId, Long usuarioId) {
        if (empleadoId == null) {
            if (rol == Rol.JEFE_AREA) {
                throw BusinessException.badRequest("Elige el empleado: un jefe de área ve a la gente de las áreas que dirige.");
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

    private static Map<String, Object> resumen(Usuario u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("correo", u.getCorreo());
        m.put("rol", u.getRol().name());
        m.put("empleadoId", u.getEmpleadoId());
        return m;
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
                    Objects.equals(id, yo));
        };
    }

    private static Instant instante(Timestamp t) {
        return t == null ? null : t.toInstant();
    }
}
