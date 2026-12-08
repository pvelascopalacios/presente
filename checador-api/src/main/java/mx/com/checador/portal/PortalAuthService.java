package mx.com.checador.portal;

import lombok.RequiredArgsConstructor;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.common.Hashes;
import mx.com.checador.domain.empleado.Empleado;
import mx.com.checador.domain.empleado.EmpleadoRepository;
import mx.com.checador.domain.organizacion.*;
import mx.com.checador.portal.PortalDtos.*;
import mx.com.checador.security.JwtService;
import mx.com.checador.security.LoginProperties;
import mx.com.checador.tenant.TenantSession;
import org.springframework.beans.factory.annotation.Value;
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

/**
 * Entrada al portal del empleado: con la clave de la empresa (subdominio), su número y su contraseña.
 * La contraseña la crea el propio empleado desde la invitación que le manda RH.
 * noRollbackFor: un intento fallido se guarda (contador y bloqueo).
 */
@Service
@Transactional(noRollbackFor = BusinessException.class)
@RequiredArgsConstructor
public class PortalAuthService {

    static final String CREDENCIALES = "Número o contraseña incorrectos.";
    private static final String PAUSADA = "El portal de tu empresa está pausado. Pregúntale a Recursos Humanos.";
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");

    private final JdbcTemplate jdbc;
    private final TenantSession tenantSession;
    private final EmpleadoRepository empleadoRepository;
    private final SucursalRepository sucursalRepository;
    private final PuestoRepository puestoRepository;
    private final EmpresaRepository empresaRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final LoginProperties loginProps;
    private final BitacoraService bitacora;

    @Value("${checador.portal.sesion-minutos:720}")
    private int sesionMinutos;

    /** Empresa de la clave, ya fijada como empresa de la sesión de base de datos; null si no existe. */
    private Map<String, Object> empresa(String clave) {
        List<Map<String, Object>> filas = jdbc.queryForList(
                "SELECT empresa_id, nombre, activo FROM portal_empresa_por_clave(?)", clave.trim().toLowerCase());
        if (filas.isEmpty()) {
            return null;
        }
        tenantSession.fijar(((Number) filas.get(0).get("empresa_id")).longValue());
        return filas.get(0);
    }

    // ---------------------------------------------------------------- entrar

    public SesionDto login(LoginRequest req) {
        Map<String, Object> emp = empresa(req.clave());
        String numero = req.numero().trim();
        Empleado e = emp == null ? null : empleadoRepository.porNumero(numero).orElse(null);
        Map<String, Object> acceso = e == null ? null : acceso(e.getEmpleadoId());
        if (e == null || acceso == null || acceso.get("password_hash") == null) {
            passwordEncoder.matches(req.password(), relleno()); // mismo tiempo de respuesta exista o no el empleado
            if (e != null && acceso != null && Boolean.TRUE.equals(acceso.get("activo"))) {
                throw BusinessException.unauthorized("Todavía no creas tu contraseña. Usa la liga que te mandó Recursos Humanos.");
            }
            throw BusinessException.unauthorized(CREDENCIALES);
        }
        Instant ahora = Instant.now();
        if (!Boolean.TRUE.equals(e.getActivo()) || !Boolean.TRUE.equals(acceso.get("activo"))) {
            throw BusinessException.unauthorized("Tu acceso al portal no está activo. Pregúntale a Recursos Humanos.");
        }
        Instant bloqueado = instante(acceso.get("bloqueado_hasta"));
        if (bloqueado != null && bloqueado.isAfter(ahora)) {
            throw new BusinessException(HttpStatus.LOCKED, bloqueo(bloqueado, e));
        }
        if (!passwordEncoder.matches(req.password(), (String) acceso.get("password_hash"))) {
            int intentos = ((Number) acceso.get("intentos_fallidos")).intValue() + 1;
            if (intentos >= loginProps.maxIntentos()) {
                Instant hasta = ahora.plus(loginProps.bloqueoMinutos(), ChronoUnit.MINUTES);
                jdbc.update("UPDATE empleado_portal SET intentos_fallidos = 0, bloqueado_hasta = ? WHERE empleado_id = ?",
                        Timestamp.from(hasta), e.getEmpleadoId());
                bitacora.registrar(null, "PORTAL_BLOQUEO", "empleado", e.getEmpleadoId(), null, null);
                throw new BusinessException(HttpStatus.LOCKED, bloqueo(hasta, e));
            }
            jdbc.update("UPDATE empleado_portal SET intentos_fallidos = ? WHERE empleado_id = ?", intentos, e.getEmpleadoId());
            throw BusinessException.unauthorized(CREDENCIALES);
        }
        if (!Boolean.TRUE.equals(emp.get("activo"))) {
            throw new BusinessException(HttpStatus.FORBIDDEN, PAUSADA);
        }
        jdbc.update("UPDATE empleado_portal SET intentos_fallidos = 0, bloqueado_hasta = NULL, ultimo_acceso = now() WHERE empleado_id = ?",
                e.getEmpleadoId());
        return sesion(e, ahora);
    }

    private String bloqueo(Instant hasta, Empleado e) {
        String zona = empresaRepository.findById(e.getEmpresaId()).map(Empresa::getZonaHoraria).orElse("America/Mexico_City");
        return "Tu acceso se bloqueó por varios intentos fallidos. Intenta de nuevo después de las "
                + HORA.format(hasta.atZone(ZoneId.of(zona))) + ".";
    }

    // ---------------------------------------------------------------- invitación

    @Transactional(readOnly = true)
    public InvitacionDto verInvitacion(InvitacionRequest req) {
        Map<String, Object> emp = empresa(req.clave());
        if (emp == null) {
            throw new BusinessException(HttpStatus.GONE, "La liga no es válida. Pídele a Recursos Humanos otra invitación.");
        }
        Empleado e = empleadoInvitado(req.token());
        return new InvitacionDto(e.getNombre(), e.getNumeroEmpleado(), (String) emp.get("nombre"));
    }

    public SesionDto activar(ActivarRequest req) {
        Map<String, Object> emp = empresa(req.clave());
        if (emp == null) {
            throw new BusinessException(HttpStatus.GONE, "La liga no es válida. Pídele a Recursos Humanos otra invitación.");
        }
        Empleado e = empleadoInvitado(req.token());
        String p = req.password();
        if (p.length() < 8 || !p.matches(".*\\p{L}.*") || !p.matches(".*\\d.*")) {
            throw BusinessException.badRequest("La contraseña debe tener al menos 8 caracteres, con letras y números.");
        }
        if (p.contains(e.getNumeroEmpleado())) {
            throw BusinessException.badRequest("La contraseña no puede contener tu número de empleado.");
        }
        if (!Boolean.TRUE.equals(emp.get("activo"))) {
            throw new BusinessException(HttpStatus.FORBIDDEN, PAUSADA);
        }
        jdbc.update("""
                UPDATE empleado_portal
                SET password_hash = ?, invitacion_hash = NULL, invitacion_expira = NULL, activado_en = now(),
                    ultimo_acceso = now(), intentos_fallidos = 0, bloqueado_hasta = NULL
                WHERE empleado_id = ?
                """, passwordEncoder.encode(p), e.getEmpleadoId());
        bitacora.registrar(null, "PORTAL_ACTIVADO", "empleado", e.getEmpleadoId(), null, null);
        return sesion(e, Instant.now());
    }

    private Empleado empleadoInvitado(String token) {
        List<Map<String, Object>> filas = jdbc.queryForList(
                "SELECT empleado_id, invitacion_expira, activo FROM empleado_portal WHERE invitacion_hash = ?",
                Hashes.sha256Hex(token.trim()));
        if (filas.isEmpty() || !Boolean.TRUE.equals(filas.get(0).get("activo"))) {
            throw new BusinessException(HttpStatus.GONE, "La liga no es válida o ya se usó. Pídele a Recursos Humanos otra invitación.");
        }
        Instant expira = instante(filas.get(0).get("invitacion_expira"));
        if (expira == null || expira.isBefore(Instant.now())) {
            throw new BusinessException(HttpStatus.GONE, "La liga ya venció. Pídele a Recursos Humanos otra invitación.");
        }
        Empleado e = empleadoRepository.findById(((Number) filas.get(0).get("empleado_id")).longValue())
                .orElseThrow(() -> new BusinessException(HttpStatus.GONE, "La liga no es válida."));
        if (!Boolean.TRUE.equals(e.getActivo())) {
            throw new BusinessException(HttpStatus.GONE, "Tu registro ya no está activo. Pregúntale a Recursos Humanos.");
        }
        return e;
    }

    // ---------------------------------------------------------------- ayudas

    private volatile String hashRelleno;

    private String relleno() {
        if (hashRelleno == null) {
            hashRelleno = passwordEncoder.encode("relleno-para-igualar-tiempos");
        }
        return hashRelleno;
    }

    private SesionDto sesion(Empleado e, Instant ahora) {
        String token = jwtService.emitirAccesoEmpleado(e.getEmpleadoId(), e.getEmpresaId(), ahora, sesionMinutos);
        return new SesionDto(token, ahora.plusSeconds(sesionMinutos * 60L), empleadoDto(e));
    }

    Map<String, Object> acceso(Long empleadoId) {
        List<Map<String, Object>> filas = jdbc.queryForList("""
                SELECT password_hash, invitacion_expira, activado_en, ultimo_acceso, intentos_fallidos, bloqueado_hasta, activo
                FROM empleado_portal WHERE empleado_id = ?
                """, empleadoId);
        return filas.isEmpty() ? null : filas.get(0);
    }

    /** Datos del empleado que se muestran en su portal. */
    public EmpleadoDto empleadoDto(Empleado e) {
        String empresa = empresaRepository.findById(e.getEmpresaId())
                .map(x -> x.getNombreComercial() != null && !x.getNombreComercial().isBlank() ? x.getNombreComercial() : x.getRazonSocial())
                .orElse("");
        String sucursal = e.getSucursalId() == null ? null : sucursalRepository.findById(e.getSucursalId()).map(Sucursal::getNombre).orElse(null);
        String puesto = e.getPuestoId() == null ? null : puestoRepository.findById(e.getPuestoId()).map(Puesto::getNombre).orElse(null);
        return new EmpleadoDto(e.getNumeroEmpleado(), e.getNombreCompleto(), e.getNombre(), empresa, sucursal, puesto,
                e.getFechaIngreso());
    }

    static Instant instante(Object o) {
        if (o instanceof Timestamp t) {
            return t.toInstant();
        }
        if (o instanceof java.time.OffsetDateTime odt) {
            return odt.toInstant();
        }
        if (o instanceof Instant i) {
            return i;
        }
        return null;
    }
}
