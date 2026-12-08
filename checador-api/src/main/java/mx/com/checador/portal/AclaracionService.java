package mx.com.checador.portal;

import lombok.RequiredArgsConstructor;
import mx.com.checador.security.AlcanceService;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.portal.PortalDtos.AclaracionDto;
import mx.com.checador.security.CurrentUserService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/** Aclaraciones que mandan los empleados desde su portal; RH las responde. */
@Service
@Transactional
@RequiredArgsConstructor
public class AclaracionService {

    private final JdbcTemplate jdbc;
    private final AlcanceService alcance;
    private final CurrentUserService currentUser;
    private final BitacoraService bitacora;

    /** estado: PENDIENTE, RESPONDIDA o vacío (todas, las últimas 200). */
    @Transactional(readOnly = true)
    public List<AclaracionDto> listar(String estado) {
        String e = estado == null ? "" : estado.trim().toUpperCase();
        return jdbc.query("""
                SELECT a.aclaracion_id, a.empleado_id, em.numero_empleado,
                       concat_ws(' ', em.nombre, em.apellido_paterno, em.apellido_materno) AS nombre,
                       a.fecha, a.mensaje, a.estado, a.respuesta, a.creado_en, a.respondido_en
                FROM aclaracion a
                JOIN empleado em ON em.empresa_id = a.empresa_id AND em.empleado_id = a.empleado_id
                WHERE (? = '' OR a.estado = ?)
                ORDER BY (a.estado = 'PENDIENTE') DESC, a.creado_en
                LIMIT 200
                """, (rs, i) -> new AclaracionDto(rs.getLong("aclaracion_id"), rs.getLong("empleado_id"),
                rs.getString("numero_empleado"), rs.getString("nombre"), rs.getDate("fecha").toLocalDate(),
                rs.getString("mensaje"), rs.getString("estado"), rs.getString("respuesta"),
                rs.getTimestamp("creado_en").toInstant(),
                rs.getTimestamp("respondido_en") == null ? null : rs.getTimestamp("respondido_en").toInstant()), e, e);
    }

    public void responder(Long id, String respuesta) {
        Long yo = currentUser.requerido().usuarioId();
        jdbc.queryForList("SELECT empleado_id FROM aclaracion WHERE aclaracion_id = ?", Long.class, id)
                .forEach(alcance::exigir);
        int n = jdbc.update("""
                UPDATE aclaracion SET estado = 'RESPONDIDA', respuesta = ?, respondido_por = ?, respondido_en = now()
                WHERE aclaracion_id = ? AND estado = 'PENDIENTE'
                """, respuesta.trim(), yo, id);
        if (n == 0) {
            throw BusinessException.conflict("Esta aclaración ya fue respondida o no existe.");
        }
        bitacora.registrar("RESPUESTA", "aclaracion", id, null, Map.of("respuesta", respuesta.trim()));
    }

    @Transactional(readOnly = true)
    public int pendientes() {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM aclaracion WHERE estado = 'PENDIENTE'", Integer.class);
        return n == null ? 0 : n;
    }
}
