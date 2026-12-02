package mx.com.checador.consola;

import lombok.RequiredArgsConstructor;
import mx.com.checador.common.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Qué puede hacer cada rol de la consola. Se revisa contra la base en cada petición, así que un cambio de
 * rol o una desactivación aplica de inmediato (no hasta que venza el token).
 */
@Component
@RequiredArgsConstructor
public class ConsolaPermisos {

    public enum Permiso {
        /** Ver la lista y el detalle de las empresas. */
        VER,
        /** Dar de alta empresas. */
        ALTA,
        /** Planes, pagos, equipos rentados o propios, suspender y reactivar. */
        COBRANZA,
        /** Restablecer el acceso de RH y administrar contadoras. */
        SOPORTE,
        /** Usuarios de la consola y su actividad. */
        EQUIPO
    }

    public static final Map<String, Set<Permiso>> POR_ROL = Map.of(
            "DUENO", EnumSet.allOf(Permiso.class),
            "COBRANZA", EnumSet.of(Permiso.VER, Permiso.COBRANZA),
            "SOPORTE", EnumSet.of(Permiso.VER, Permiso.SOPORTE),
            "VENTAS", EnumSet.of(Permiso.VER, Permiso.ALTA));

    private final JdbcTemplate jdbc;

    public static List<String> de(String rol) {
        return POR_ROL.getOrDefault(rol, Set.of()).stream().map(Enum::name).sorted().toList();
    }

    /** Devuelve el adminId si puede; si no, 401 (cuenta inválida) o 403 (sin permiso o debe cambiar contraseña). */
    public Long requiere(Jwt jwt, Permiso permiso) {
        Long adminId = Long.valueOf(jwt.getSubject());
        Map<String, Object> f = jdbc.queryForList(
                        "SELECT rol, activo, debe_cambiar_password FROM plataforma_admin WHERE admin_id = ?", adminId)
                .stream().findFirst()
                .orElseThrow(() -> BusinessException.unauthorized("Tu sesión de la consola ya no es válida."));
        if (!Boolean.TRUE.equals(f.get("activo"))) {
            throw BusinessException.unauthorized("Tu cuenta de la consola fue desactivada.");
        }
        if (Boolean.TRUE.equals(f.get("debe_cambiar_password"))) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "Cambia tu contraseña temporal en Mi cuenta para continuar.");
        }
        if (!POR_ROL.getOrDefault((String) f.get("rol"), Set.of()).contains(permiso)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "Tu rol en la consola no permite hacer esto.");
        }
        return adminId;
    }
}
