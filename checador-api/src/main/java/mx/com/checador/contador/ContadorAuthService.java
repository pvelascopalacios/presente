package mx.com.checador.contador;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mx.com.checador.common.BusinessException;
import mx.com.checador.contador.dto.ContadorDto;
import mx.com.checador.contador.dto.ContadorSesionDto;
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
 * Entrada de contadores (tabla contador, sin empresa). Mismas reglas que el panel: 5 intentos fallidos
 * bloquean la cuenta un rato.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ContadorAuthService {

    private static final String CREDENCIALES_INVALIDAS = "Correo o contraseña incorrectos.";
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");
    private static final ZoneId MX = ZoneId.of("America/Mexico_City");

    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final LoginProperties loginProps;
    private final ContadorProperties props;

    @Transactional(noRollbackFor = BusinessException.class)
    public ContadorSesionDto entrar(String correo, String password) {
        List<Map<String, Object>> filas = jdbc.queryForList("""
                SELECT contador_id, password_hash, activo, intentos_fallidos, bloqueado_hasta
                FROM contador WHERE lower(correo) = lower(?) FOR UPDATE
                """, correo.trim());
        if (filas.isEmpty()) {
            passwordEncoder.matches(password, hashRelleno());
            throw BusinessException.unauthorized(CREDENCIALES_INVALIDAS);
        }
        Map<String, Object> f = filas.get(0);
        long id = ((Number) f.get("contador_id")).longValue();
        Instant ahora = Instant.now();

        if (!Boolean.TRUE.equals(f.get("activo"))) {
            throw BusinessException.unauthorized("Tu acceso está desactivado. Contacta a quien te dio de alta.");
        }
        Timestamp bloqueo = (Timestamp) f.get("bloqueado_hasta");
        if (bloqueo != null && bloqueo.toInstant().isAfter(ahora)) {
            throw new BusinessException(HttpStatus.LOCKED, mensajeBloqueo(bloqueo.toInstant()));
        }
        if (!passwordEncoder.matches(password, (String) f.get("password_hash"))) {
            int intentos = ((Number) f.get("intentos_fallidos")).intValue() + 1;
            if (intentos >= loginProps.maxIntentos()) {
                Instant hasta = ahora.plus(loginProps.bloqueoMinutos(), ChronoUnit.MINUTES);
                jdbc.update("UPDATE contador SET intentos_fallidos = 0, bloqueado_hasta = ? WHERE contador_id = ?",
                        Timestamp.from(hasta), id);
                log.warn("Contador {} bloqueado por intentos fallidos", id);
                throw new BusinessException(HttpStatus.LOCKED, mensajeBloqueo(hasta));
            }
            jdbc.update("UPDATE contador SET intentos_fallidos = ? WHERE contador_id = ?", intentos, id);
            throw BusinessException.unauthorized(CREDENCIALES_INVALIDAS);
        }
        jdbc.update("""
                UPDATE contador SET intentos_fallidos = 0, bloqueado_hasta = NULL, ultimo_acceso = ?
                WHERE contador_id = ?""", Timestamp.from(ahora), id);
        return sesion(yo(id), ahora);
    }

    @Transactional(readOnly = true)
    public ContadorDto yo(Long contadorId) {
        return jdbc.query("SELECT contador_id, nombre, correo, debe_cambiar_password FROM contador WHERE contador_id = ? AND activo",
                        (rs, i) -> new ContadorDto(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getBoolean(4)),
                        contadorId)
                .stream().findFirst()
                .orElseThrow(() -> BusinessException.unauthorized("Tu sesión ya no es válida. Vuelve a entrar."));
    }

    @Transactional(noRollbackFor = BusinessException.class)
    public ContadorSesionDto cambiarPassword(Long contadorId, String actual, String nueva) {
        String hash = jdbc.query("SELECT password_hash FROM contador WHERE contador_id = ? AND activo",
                        (rs, i) -> rs.getString(1), contadorId)
                .stream().findFirst()
                .orElseThrow(() -> BusinessException.unauthorized("Tu sesión ya no es válida. Vuelve a entrar."));
        if (!passwordEncoder.matches(actual, hash)) {
            throw BusinessException.unprocessable("La contraseña actual no es correcta.");
        }
        if (actual.equals(nueva)) {
            throw BusinessException.badRequest("La contraseña nueva debe ser distinta de la actual.");
        }
        if (nueva.chars().distinct().count() < 6) {
            throw BusinessException.badRequest("La contraseña es demasiado simple: usa letras, números y más variedad.");
        }
        jdbc.update("UPDATE contador SET password_hash = ?, debe_cambiar_password = false WHERE contador_id = ?",
                passwordEncoder.encode(nueva), contadorId);
        return sesion(yo(contadorId), Instant.now());
    }

    private ContadorSesionDto sesion(ContadorDto c, Instant ahora) {
        String token = jwtService.emitirAccesoContador(c.contadorId(), c.correo(), ahora, props.sesionMinutos());
        return new ContadorSesionDto(token, props.sesionMinutos() * 60L, c);
    }

    private static String mensajeBloqueo(Instant hasta) {
        return "Demasiados intentos. Podrás volver a intentar a las " + HORA.format(hasta.atZone(MX)) + ".";
    }

    private volatile String hashRelleno;

    private String hashRelleno() {
        if (hashRelleno == null) {
            hashRelleno = passwordEncoder.encode("relleno-" + UUID.randomUUID());
        }
        return hashRelleno;
    }
}
