package mx.com.checador.auth;

import lombok.RequiredArgsConstructor;
import mx.com.checador.auth.dto.SesionDto;
import mx.com.checador.auth.dto.UsuarioSesionDto;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.auth.RefreshToken;
import mx.com.checador.domain.auth.RefreshTokenRepository;
import mx.com.checador.domain.organizacion.Empresa;
import mx.com.checador.domain.organizacion.EmpresaRepository;
import mx.com.checador.domain.seguridad.Rol;
import mx.com.checador.domain.seguridad.Usuario;
import mx.com.checador.domain.seguridad.UsuarioRepository;
import mx.com.checador.security.JwtService;
import mx.com.checador.security.LoginProperties;
import mx.com.checador.tenant.TenantSession;
import mx.com.checador.security.AccesoUsuario;
import mx.com.checador.security.AccesoUsuarioRepository;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.InetAddress;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Login, renovación y cierre de sesión.
 * noRollbackFor: un intento fallido se debe guardar (contador, bloqueo y bitácora)
 * aunque la respuesta sea un error.
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final String CREDENCIALES_INVALIDAS = "Correo o contraseña incorrectos.";
    private static final String EMPRESA_PAUSADA =
            "El panel de tu empresa está pausado. Comunícate con tu proveedor para reactivarlo.";
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");

    private final JdbcTemplate jdbcTemplate;
    private final UsuarioRepository usuarioRepository;
    private final EmpresaRepository empresaRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final LoginProperties loginProps;
    private final TenantSession tenantSession;
    private final AccesoUsuarioRepository accesos;
    private final BitacoraService bitacora;

    @Transactional(noRollbackFor = BusinessException.class)
    public SesionDto login(String correo, String password, InetAddress ip, String userAgent) {
        return login(correo, password, null, ip, userAgent);
    }

    /**
     * @param clave subdominio desde el que se entra (p. ej. "constructora-mixteca"); si viene, el usuario
     *              debe ser de esa empresa. Si no coincide se responde igual que con una contraseña incorrecta.
     */
    @Transactional(noRollbackFor = BusinessException.class)
    public SesionDto login(String correo, String password, String clave, InetAddress ip, String userAgent) {
        List<Map<String, Object>> filas = jdbcTemplate.queryForList(
                "SELECT usuario_id, empresa_id FROM auth_usuario_por_correo(?)", correo.trim());
        if (filas.isEmpty()) {
            passwordEncoder.matches(password, hashRelleno());
            throw BusinessException.unauthorized(CREDENCIALES_INVALIDAS);
        }
        Long usuarioId = ((Number) filas.get(0).get("usuario_id")).longValue();
        Long empresaId = ((Number) filas.get(0).get("empresa_id")).longValue();
        tenantSession.fijar(empresaId);

        Usuario u = usuarioRepository.findById(usuarioId)
                .orElseThrow(() -> BusinessException.unauthorized(CREDENCIALES_INVALIDAS));
        Empresa empresa = empresaRepository.findById(empresaId)
                .orElseThrow(() -> BusinessException.unauthorized(CREDENCIALES_INVALIDAS));
        // Los usuarios de contador no entran por aquí: su acceso es por /contador (contraseña inválida a propósito).
        if (u.getRol() == Rol.CONTADOR) {
            passwordEncoder.matches(password, hashRelleno());
            throw BusinessException.unauthorized(CREDENCIALES_INVALIDAS);
        }
        if (clave != null && !clave.isBlank() && !clave.trim().equalsIgnoreCase(empresa.getClave())) {
            passwordEncoder.matches(password, hashRelleno());
            throw BusinessException.unauthorized(CREDENCIALES_INVALIDAS);
        }
        Instant ahora = Instant.now();

        if (!Boolean.TRUE.equals(u.getActivo())) {
            throw BusinessException.unauthorized("Tu cuenta está desactivada. Contacta a Recursos Humanos.");
        }
        if (u.getBloqueadoHasta() != null && u.getBloqueadoHasta().isAfter(ahora)) {
            throw new BusinessException(HttpStatus.LOCKED, mensajeBloqueo(u.getBloqueadoHasta()));
        }

        if (!passwordEncoder.matches(password, u.getPasswordHash())) {
            int intentos = u.getIntentosFallidos() + 1;
            boolean bloquear = intentos >= loginProps.maxIntentos();
            if (bloquear) {
                u.setBloqueadoHasta(ahora.plus(loginProps.bloqueoMinutos(), ChronoUnit.MINUTES));
                u.setIntentosFallidos((short) 0);
            } else {
                u.setIntentosFallidos((short) intentos);
            }
            usuarioRepository.save(u);
            bitacora.registrar(u.getUsuarioId(), bloquear ? "LOGIN_BLOQUEO" : "LOGIN_FALLIDO",
                    "usuario", u.getUsuarioId(), null, Map.of("intento", intentos));
            if (bloquear) {
                throw new BusinessException(HttpStatus.LOCKED, mensajeBloqueo(u.getBloqueadoHasta()));
            }
            throw BusinessException.unauthorized(CREDENCIALES_INVALIDAS);
        }

        if (!Boolean.TRUE.equals(empresa.getActivo())) {
            bitacora.registrar(u.getUsuarioId(), "LOGIN_EMPRESA_SUSPENDIDA", "usuario", u.getUsuarioId(), null, null);
            throw new BusinessException(HttpStatus.FORBIDDEN, EMPRESA_PAUSADA);
        }

        u.setIntentosFallidos((short) 0);
        u.setBloqueadoHasta(null);
        u.setUltimoAcceso(ahora);
        usuarioRepository.save(u);
        bitacora.registrar(u.getUsuarioId(), "LOGIN", "usuario", u.getUsuarioId(), null, null);
        return emitirSesion(u, ahora, ip, userAgent, null);
    }

    @Transactional(noRollbackFor = BusinessException.class)
    public SesionDto refrescar(String refreshToken, InetAddress ip, String userAgent) {
        Jwt jwt = leer(refreshToken);
        tenantSession.fijar(JwtService.empresaId(jwt));
        Instant ahora = Instant.now();

        RefreshToken actual = refreshTokenRepository.findByJti(UUID.fromString(jwt.getId()))
                .orElseThrow(() -> BusinessException.unauthorized("La sesión no es válida. Inicia sesión de nuevo."));

        if (actual.getRevocadoEn() != null) {
            // Un token ya usado o revocado que vuelve a llegar indica posible robo: se cierran todas sus sesiones.
            refreshTokenRepository.revocarTodos(actual.getUsuarioId(), ahora);
            bitacora.registrar(actual.getUsuarioId(), "REFRESH_REUTILIZADO", "usuario", actual.getUsuarioId(), null,
                    Map.of("jti", actual.getJti().toString()));
            throw BusinessException.unauthorized("Tu sesión se cerró por seguridad. Inicia sesión de nuevo.");
        }
        if (actual.getExpiraEn().isBefore(ahora)) {
            throw BusinessException.unauthorized("Tu sesión expiró. Inicia sesión de nuevo.");
        }

        Usuario u = usuarioRepository.findById(actual.getUsuarioId())
                .filter(x -> Boolean.TRUE.equals(x.getActivo()))
                .orElseThrow(() -> BusinessException.unauthorized("Tu cuenta está desactivada. Contacta a Recursos Humanos."));
        boolean empresaActiva = empresaRepository.findById(u.getEmpresaId())
                .map(e -> Boolean.TRUE.equals(e.getActivo())).orElse(false);
        if (!empresaActiva) {
            throw BusinessException.unauthorized(EMPRESA_PAUSADA);
        }

        return emitirSesion(u, ahora, ip, userAgent, actual);
    }

    @Transactional
    public void cerrarSesion(String refreshToken) {
        Jwt jwt;
        try {
            jwt = leer(refreshToken);
        } catch (BusinessException e) {
            return; // Token inválido o vencido: no hay sesión que cerrar.
        }
        tenantSession.fijar(JwtService.empresaId(jwt));
        refreshTokenRepository.findByJti(UUID.fromString(jwt.getId())).ifPresent(rt -> {
            if (rt.getRevocadoEn() == null) {
                rt.setRevocadoEn(Instant.now());
                refreshTokenRepository.save(rt);
                bitacora.registrar(rt.getUsuarioId(), "LOGOUT", "usuario", rt.getUsuarioId(), null, null);
            }
        });
    }

    /**
     * Cambia la contraseña del usuario de la sesión. Cierra todas sus sesiones (otros navegadores incluidos)
     * y devuelve una nueva, ya sin la marca de contraseña temporal.
     */
    @Transactional(noRollbackFor = BusinessException.class)
    public SesionDto cambiarPassword(Long usuarioId, String actual, String nueva, InetAddress ip, String userAgent) {
        Usuario u = usuarioRepository.findById(usuarioId)
                .filter(x -> Boolean.TRUE.equals(x.getActivo()))
                .orElseThrow(() -> BusinessException.unauthorized("Tu cuenta está desactivada. Contacta a Recursos Humanos."));
        if (!passwordEncoder.matches(actual, u.getPasswordHash())) {
            bitacora.registrar(u.getUsuarioId(), "PASSWORD_CAMBIO_FALLIDO", "usuario", u.getUsuarioId(), null, null);
            throw BusinessException.unprocessable("La contraseña actual no es correcta.");
        }
        if (actual.equals(nueva)) {
            throw BusinessException.badRequest("La contraseña nueva debe ser distinta de la actual.");
        }
        String usuarioCorreo = u.getCorreo().split("@")[0].toLowerCase();
        if (usuarioCorreo.length() >= 4 && nueva.toLowerCase().contains(usuarioCorreo)) {
            throw BusinessException.badRequest("La contraseña no debe contener tu correo.");
        }
        if (nueva.chars().distinct().count() < 5) {
            throw BusinessException.badRequest("La contraseña es demasiado simple: usa letras, números y más variedad.");
        }
        Instant ahora = Instant.now();
        boolean eraTemporal = Boolean.TRUE.equals(u.getDebeCambiarPassword());
        u.setPasswordHash(passwordEncoder.encode(nueva));
        u.setDebeCambiarPassword(false);
        u.setPasswordCambiadoEn(ahora);
        usuarioRepository.save(u);
        refreshTokenRepository.revocarTodos(u.getUsuarioId(), ahora);
        bitacora.registrar(u.getUsuarioId(), "PASSWORD_CAMBIO", "usuario", u.getUsuarioId(), null,
                Map.of("eraTemporal", eraTemporal));
        return emitirSesion(u, ahora, ip, userAgent, null);
    }

    /**
     * Sesión del panel para un usuario ya autenticado por otro medio (el contador que elige una empresa).
     * Requiere la empresa fijada en la transacción.
     */
    @Transactional
    public SesionDto sesionDeUsuario(Long usuarioId, InetAddress ip, String userAgent) {
        Usuario u = usuarioRepository.findById(usuarioId)
                .filter(x -> Boolean.TRUE.equals(x.getActivo()))
                .orElseThrow(() -> BusinessException.unauthorized("Ya no tienes acceso a esta empresa."));
        Instant ahora = Instant.now();
        u.setUltimoAcceso(ahora);
        usuarioRepository.save(u);
        bitacora.registrar(u.getUsuarioId(), "LOGIN_CONTADOR", "usuario", u.getUsuarioId(), null, null);
        return emitirSesion(u, ahora, ip, userAgent, null);
    }

    private SesionDto emitirSesion(Usuario u, Instant ahora, InetAddress ip, String userAgent, RefreshToken anterior) {
        UUID jti = UUID.randomUUID();
        Instant expira = jwtService.refreshExpira(ahora);

        if (anterior != null) {
            anterior.setRevocadoEn(ahora);
            anterior.setReemplazadoPor(jti);
            refreshTokenRepository.save(anterior);
        }

        RefreshToken rt = new RefreshToken();
        rt.setEmpresaId(u.getEmpresaId());
        rt.setUsuarioId(u.getUsuarioId());
        rt.setJti(jti);
        rt.setExpiraEn(expira);
        rt.setIp(ip);
        rt.setUserAgent(userAgent == null ? null : userAgent.substring(0, Math.min(userAgent.length(), 300)));
        refreshTokenRepository.save(rt);

        // Permisos y alcance del usuario con permisos; el administrador y el contador no los usan.
        AccesoUsuario acceso = u.getRol() == Rol.JEFE_AREA
                ? accesos.buscar(u.getUsuarioId()).orElse(null)
                : null;
        List<String> permisos = acceso == null ? List.of() : acceso.nombresPermisos();
        return new SesionDto(
                jwtService.emitirAcceso(u, ahora, permisos),
                jwtService.emitirRefresh(u, jti, ahora, expira),
                jwtService.accessSegundos(),
                new UsuarioSesionDto(u.getUsuarioId(), u.getEmpresaId(), u.getEmpleadoId(), u.getCorreo(), u.getRol(),
                        Boolean.TRUE.equals(u.getDebeCambiarPassword()),
                        acceso == null ? null : acceso.plantilla(), permisos,
                        acceso == null ? AccesoUsuario.TODO : acceso.alcance()));
    }

    /** Hash de relleno para que un correo inexistente tarde lo mismo que uno real. */
    private volatile String hashRelleno;

    private String hashRelleno() {
        if (hashRelleno == null) {
            hashRelleno = passwordEncoder.encode("relleno-" + UUID.randomUUID());
        }
        return hashRelleno;
    }

    private Jwt leer(String token) {
        try {
            return jwtService.leerRefresh(token);
        } catch (JwtException e) {
            throw BusinessException.unauthorized("La sesión no es válida o expiró. Inicia sesión de nuevo.");
        }
    }

    private static String mensajeBloqueo(Instant hasta) {
        String hora = HORA.format(hasta.atZone(ZoneId.of("America/Mexico_City")));
        return "Tu cuenta se bloqueó por varios intentos fallidos. Intenta de nuevo después de las " + hora + ".";
    }
}
