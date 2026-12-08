package mx.com.checador.security;

import lombok.RequiredArgsConstructor;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.seguridad.Rol;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * A quién ve el usuario del panel. El administrador de RH y el contador ven a todos; un usuario con permisos
 * (rol JEFE_AREA) ve según su alcance: toda la empresa, ciertas sucursales o las áreas que dirige.
 * Nunca se ve a sí mismo: así no aprueba ni corrige lo suyo.
 * Sin usuario del panel (kiosco, portal del empleado, tareas programadas) no se filtra nada.
 * El resultado se guarda durante la petición para no repetir la consulta.
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class AlcanceService {

    private static final String ATRIBUTO = AlcanceService.class.getName() + ".empleados";
    private static final String TODOS = "TODOS";

    private final CurrentUserService currentUser;
    private final AccesoUsuarioRepository accesos;
    private final JdbcTemplate jdbc;

    /** Los empleados que ve, o vacío si ve a todos. */
    public Optional<Set<Long>> empleados() {
        RequestAttributes req = RequestContextHolder.getRequestAttributes();
        Object guardado = req == null ? null : req.getAttribute(ATRIBUTO, RequestAttributes.SCOPE_REQUEST);
        if (guardado != null) {
            return TODOS.equals(guardado) ? Optional.empty() : Optional.of(cast(guardado));
        }
        Optional<Set<Long>> r = calcular();
        if (req != null) {
            req.setAttribute(ATRIBUTO, r.<Object>map(x -> x).orElse(TODOS), RequestAttributes.SCOPE_REQUEST);
        }
        return r;
    }

    public boolean limitado() {
        return empleados().isPresent();
    }

    public boolean ve(Long empleadoId) {
        return empleados().map(s -> s.contains(empleadoId)).orElse(true);
    }

    /** Para acciones sobre una persona: si no está en su alcance, 403. */
    public void exigir(Long empleadoId) {
        if (empleadoId != null && !ve(empleadoId)) {
            throw BusinessException.forbidden("Esa persona no está entre la gente que tienes a tu cargo.");
        }
    }

    public <T> List<T> filtrar(List<T> lista, Function<T, Long> empleadoId) {
        Optional<Set<Long>> s = empleados();
        return s.isEmpty() ? lista : lista.stream().filter(x -> s.get().contains(empleadoId.apply(x))).toList();
    }

    /** Las sucursales que puede elegir al dar de alta personas (vacío = cualquiera; null = ninguna). */
    public Optional<List<Long>> sucursalesParaAlta() {
        Optional<CurrentUser> yo = currentUser.opcional();
        if (yo.isEmpty() || yo.get().rol() != Rol.JEFE_AREA) {
            return Optional.empty();
        }
        AccesoUsuario a = accesos.buscar(yo.get().usuarioId()).orElse(null);
        if (a == null || AccesoUsuario.AREAS.equals(a.alcance())) {
            return Optional.of(List.of());
        }
        return AccesoUsuario.TODO.equals(a.alcance()) ? Optional.empty() : Optional.of(a.sucursales());
    }

    // ------------------------------------------------------------------

    private Optional<Set<Long>> calcular() {
        Optional<CurrentUser> yo = currentUser.opcional();
        if (yo.isEmpty()) {
            return Optional.empty();
        }
        return deUsuario(yo.get().usuarioId(), yo.get().rol());
    }

    /**
     * Los empleados que ve un usuario dado, sin petición de por medio (avisos por correo y tareas programadas).
     * Vacío = ve a todos. Requiere la empresa ya fijada.
     */
    public Optional<Set<Long>> deUsuario(Long usuarioId, Rol rol) {
        if (rol != Rol.JEFE_AREA) {
            return Optional.empty();
        }
        AccesoUsuario a = accesos.buscar(usuarioId).orElse(null);
        if (a == null) {
            return Optional.of(Set.of());
        }
        long propio = a.empleadoId() == null ? 0L : a.empleadoId();
        List<Long> ids = switch (a.alcance()) {
            case AccesoUsuario.TODO -> jdbc.queryForList(
                    "SELECT empleado_id FROM empleado WHERE empleado_id <> ?", Long.class, propio);
            case AccesoUsuario.SUCURSALES -> jdbc.queryForList("""
                    SELECT empleado_id FROM empleado
                    WHERE sucursal_id = ANY (?::bigint[]) AND empleado_id <> ?
                    """, Long.class, "{" + String.join(",", a.sucursales().stream().map(String::valueOf).toList()) + "}",
                    propio);
            default -> a.empleadoId() == null ? List.of() : jdbc.queryForList("""
                    SELECT e.empleado_id
                    FROM empleado e
                    LEFT JOIN area ar ON ar.empresa_id = e.empresa_id AND ar.area_id = e.area_id
                    WHERE (e.jefe_id = ? OR ar.jefe_empleado_id = ?) AND e.empleado_id <> ?
                    """, Long.class, a.empleadoId(), a.empleadoId(), a.empleadoId());
        };
        return Optional.of(new HashSet<>(ids));
    }

    @SuppressWarnings("unchecked")
    private static Set<Long> cast(Object o) {
        return (Set<Long>) o;
    }
}
