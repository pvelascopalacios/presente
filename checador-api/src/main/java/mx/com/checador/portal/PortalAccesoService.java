package mx.com.checador.portal;

import lombok.RequiredArgsConstructor;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.common.Hashes;
import mx.com.checador.domain.empleado.Empleado;
import mx.com.checador.domain.empleado.EmpleadoRepository;
import mx.com.checador.domain.organizacion.EmpresaRepository;
import mx.com.checador.portal.PortalDtos.AccesoDto;
import mx.com.checador.portal.PortalDtos.InvitacionCreadaDto;
import mx.com.checador.security.CurrentUserService;
import mx.com.checador.tenant.TenantContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Map;

/** RH invita a un empleado a su portal, ve si ya entró y le quita el acceso. */
@Service
@Transactional
@RequiredArgsConstructor
public class PortalAccesoService {

    private static final int DIAS_INVITACION = 3;

    private final JdbcTemplate jdbc;
    private final EmpleadoRepository empleadoRepository;
    private final EmpresaRepository empresaRepository;
    private final PortalAuthService auth;
    private final CurrentUserService currentUser;
    private final BitacoraService bitacora;
    private final SecureRandom azar = new SecureRandom();

    /**
     * Dirección del portal. Con {clave} se arma el subdominio de la empresa
     * (https://{clave}.presentechecador.com); sin él, la clave va en la liga (?c=), útil en desarrollo.
     */
    @Value("${checador.portal.url:http://localhost:4200}")
    private String urlPortal;

    @Transactional(readOnly = true)
    public AccesoDto estado(Long empleadoId) {
        empleado(empleadoId);
        Map<String, Object> a = auth.acceso(empleadoId);
        if (a == null) {
            return new AccesoDto("SIN_ACCESO", null, null, null);
        }
        Instant expira = PortalAuthService.instante(a.get("invitacion_expira"));
        String estado = !Boolean.TRUE.equals(a.get("activo")) ? "DESACTIVADO"
                : a.get("password_hash") != null ? "ACTIVO"
                : expira != null ? "INVITADO" : "SIN_ACCESO";
        return new AccesoDto(estado, expira, PortalAuthService.instante(a.get("activado_en")),
                PortalAuthService.instante(a.get("ultimo_acceso")));
    }

    /** Nueva invitación (la anterior deja de servir). Si ya tenía contraseña, la conserva hasta que use la nueva liga. */
    public InvitacionCreadaDto invitar(Long empleadoId) {
        Empleado e = empleado(empleadoId);
        if (!Boolean.TRUE.equals(e.getActivo())) {
            throw BusinessException.unprocessable("El empleado está dado de baja.");
        }
        byte[] bytes = new byte[24];
        azar.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant expira = Instant.now().plus(DIAS_INVITACION, ChronoUnit.DAYS);
        Long yo = currentUser.requerido().usuarioId();
        jdbc.update("""
                INSERT INTO empleado_portal (empresa_id, empleado_id, invitacion_hash, invitacion_expira, invitado_por, invitado_en, activo)
                VALUES (?, ?, ?, ?, ?, now(), true)
                ON CONFLICT (empresa_id, empleado_id) DO UPDATE
                SET invitacion_hash = EXCLUDED.invitacion_hash, invitacion_expira = EXCLUDED.invitacion_expira,
                    invitado_por = EXCLUDED.invitado_por, invitado_en = now(), activo = true,
                    intentos_fallidos = 0, bloqueado_hasta = NULL
                """, TenantContext.require(), empleadoId, Hashes.sha256Hex(token), Timestamp.from(expira), yo);
        bitacora.registrar("PORTAL_INVITACION", "empleado", empleadoId, null, Map.of("expira", expira.toString()));
        String clave = empresaRepository.findById(e.getEmpresaId()).orElseThrow().getClave();
        return new InvitacionCreadaDto(liga(clave, token), expira, e.getNombre(), e.getTelefono());
    }

    /** Quita el acceso: la contraseña deja de servir y cualquier sesión abierta se corta en su siguiente consulta. */
    public void quitar(Long empleadoId) {
        empleado(empleadoId);
        int n = jdbc.update("""
                UPDATE empleado_portal SET activo = false, invitacion_hash = NULL, invitacion_expira = NULL
                WHERE empleado_id = ?
                """, empleadoId);
        if (n == 0) {
            throw BusinessException.notFound("El empleado no tiene acceso al portal.");
        }
        bitacora.registrar("PORTAL_QUITADO", "empleado", empleadoId, null, null);
    }

    private String liga(String clave, String token) {
        String c = URLEncoder.encode(clave, StandardCharsets.UTF_8);
        String t = URLEncoder.encode(token, StandardCharsets.UTF_8);
        String base = urlPortal.replaceAll("/+$", "");
        if (base.contains("{clave}")) {
            return base.replace("{clave}", c) + "/mi/activar?t=" + t;
        }
        return base + "/mi/activar?c=" + c + "&t=" + t;
    }

    private Empleado empleado(Long id) {
        return empleadoRepository.findById(id).orElseThrow(() -> BusinessException.notFound("El empleado no existe."));
    }
}
