package mx.com.checador.consola;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mx.com.checador.common.BusinessException;
import mx.com.checador.consola.dto.AdminConsolaDto;
import mx.com.checador.consola.dto.ConsolaSesionDto;
import mx.com.checador.security.JwtService;
import mx.com.checador.security.LoginProperties;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Entrada a la consola. Los superadministradores viven en plataforma_admin (sin empresa, sin RLS).
 * Mismas reglas que el panel: 5 intentos fallidos bloquean la cuenta un rato.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ConsolaAuthService {

    private static final String CREDENCIALES_INVALIDAS = "Correo o contraseña incorrectos.";
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");

    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final LoginProperties loginProps;
    private final ConsolaProperties props;

    @Transactional(noRollbackFor = BusinessException.class)
    public ConsolaSesionDto entrar(String correo, String password) {
        List<Map<String, Object>> filas = jdbc.queryForList("""
                SELECT admin_id, nombre, correo, password_hash, activo, intentos_fallidos, bloqueado_hasta,
                       rol, debe_cambiar_password
                FROM plataforma_admin WHERE lower(correo) = lower(?) FOR UPDATE
                """, correo.trim());
        if (filas.isEmpty()) {
            passwordEncoder.matches(password, hashRelleno());
            throw BusinessException.unauthorized(CREDENCIALES_INVALIDAS);
        }
        Map<String, Object> f = filas.get(0);
        long adminId = ((Number) f.get("admin_id")).longValue();
        Instant ahora = Instant.now();

        if (!Boolean.TRUE.equals(f.get("activo"))) {
            throw BusinessException.unauthorized("Esta cuenta de la consola está desactivada.");
        }
        Timestamp bloqueo = (Timestamp) f.get("bloqueado_hasta");
        if (bloqueo != null && bloqueo.toInstant().isAfter(ahora)) {
            throw new BusinessException(HttpStatus.LOCKED, mensajeBloqueo(bloqueo.toInstant()));
        }

        if (!passwordEncoder.matches(password, (String) f.get("password_hash"))) {
            int intentos = ((Number) f.get("intentos_fallidos")).intValue() + 1;
            if (intentos >= loginProps.maxIntentos()) {
                Instant hasta = ahora.plus(loginProps.bloqueoMinutos(), ChronoUnit.MINUTES);
                jdbc.update("UPDATE plataforma_admin SET intentos_fallidos = 0, bloqueado_hasta = ? WHERE admin_id = ?",
                        Timestamp.from(hasta), adminId);
                log.warn("Consola: cuenta {} bloqueada por intentos fallidos", f.get("correo"));
                throw new BusinessException(HttpStatus.LOCKED, mensajeBloqueo(hasta));
            }
            jdbc.update("UPDATE plataforma_admin SET intentos_fallidos = ? WHERE admin_id = ?", intentos, adminId);
            throw BusinessException.unauthorized(CREDENCIALES_INVALIDAS);
        }

        jdbc.update("""
                UPDATE plataforma_admin SET intentos_fallidos = 0, bloqueado_hasta = NULL, ultimo_acceso = ?
                WHERE admin_id = ?""", Timestamp.from(ahora), adminId);
        log.info("Consola: entró {}", f.get("correo"));
        String rol = (String) f.get("rol");
        return sesion(new AdminConsolaDto(adminId, (String) f.get("nombre"), (String) f.get("correo"), rol,
                ConsolaPermisos.de(rol), Boolean.TRUE.equals(f.get("debe_cambiar_password"))), ahora);
    }

    @Transactional(readOnly = true)
    public AdminConsolaDto yo(Long adminId) {
        return jdbc.query("""
                        SELECT admin_id, nombre, correo, rol, debe_cambiar_password
                        FROM plataforma_admin WHERE admin_id = ? AND activo""",
                        (rs, i) -> new AdminConsolaDto(rs.getLong("admin_id"), rs.getString("nombre"), rs.getString("correo"),
                                rs.getString("rol"), ConsolaPermisos.de(rs.getString("rol")),
                                rs.getBoolean("debe_cambiar_password")),
                        adminId)
                .stream().findFirst()
                .orElseThrow(() -> BusinessException.unauthorized("Tu sesión de la consola ya no es válida."));
    }

    @Transactional(noRollbackFor = BusinessException.class)
    public ConsolaSesionDto cambiarPassword(Long adminId, String actual, String nueva) {
        String hash = jdbc.query("SELECT password_hash FROM plataforma_admin WHERE admin_id = ? AND activo",
                        (rs, i) -> rs.getString(1), adminId)
                .stream().findFirst()
                .orElseThrow(() -> BusinessException.unauthorized("Tu sesión de la consola ya no es válida."));
        if (!passwordEncoder.matches(actual, hash)) {
            throw BusinessException.unprocessable("La contraseña actual no es correcta.");
        }
        if (actual.equals(nueva)) {
            throw BusinessException.badRequest("La contraseña nueva debe ser distinta de la actual.");
        }
        if (nueva.chars().distinct().count() < 6) {
            throw BusinessException.badRequest("La contraseña es demasiado simple: usa letras, números y más variedad.");
        }
        jdbc.update("UPDATE plataforma_admin SET password_hash = ?, debe_cambiar_password = false WHERE admin_id = ?",
                passwordEncoder.encode(nueva), adminId);
        return sesion(yo(adminId), Instant.now());
    }

    /** Crea el primer superadministrador si todavía no hay ninguno (lo llama ConsolaBootstrap al arrancar). */
    @Transactional
    public boolean crearPrimeroSiNoHay(String correo, String nombre, String password) {
        Integer hay = jdbc.queryForObject("SELECT count(*) FROM plataforma_admin", Integer.class);
        if (hay != null && hay > 0) {
            return false;
        }
        jdbc.update("INSERT INTO plataforma_admin (correo, nombre, password_hash) VALUES (lower(?), ?, ?)",
                correo.trim(), nombre == null || nombre.isBlank() ? "Superadministrador" : nombre.trim(),
                passwordEncoder.encode(password));
        return true;
    }

    @Transactional(readOnly = true)
    public boolean hayAdmins() {
        Integer hay = jdbc.queryForObject("SELECT count(*) FROM plataforma_admin", Integer.class);
        return hay != null && hay > 0;
    }

    private ConsolaSesionDto sesion(AdminConsolaDto admin, Instant ahora) {
        String token = jwtService.emitirAccesoConsola(admin.adminId(), admin.correo(), ahora, props.sesionMinutos());
        return new ConsolaSesionDto(token, props.sesionMinutos() * 60L, admin);
    }

    private volatile String hashRelleno;

    private String hashRelleno() {
        if (hashRelleno == null) {
            hashRelleno = passwordEncoder.encode("relleno-" + UUID.randomUUID());
        }
        return hashRelleno;
    }

    private static String mensajeBloqueo(Instant hasta) {
        String hora = HORA.format(hasta.atZone(ZoneId.of("America/Mexico_City")));
        return "La cuenta se bloqueó por varios intentos fallidos. Intenta de nuevo después de las " + hora + ".";
    }
}
