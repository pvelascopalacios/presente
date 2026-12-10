package mx.com.checador.contacto;

import lombok.RequiredArgsConstructor;
import mx.com.checador.common.BusinessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * Las solicitudes del formulario de la página para la consola. La tabla no es de una empresa (sin RLS), así
 * que no lleva @Transactional de empresa: cada consulta es una sola sentencia.
 */
@Service
@RequiredArgsConstructor
public class SolicitudesConsolaService {

    static final Map<String, String> ESTADOS = Map.of(
            "NUEVA", "Nueva",
            "CONTACTADA", "Contactada",
            "CLIENTE", "Cliente",
            "DESCARTADA", "Descartada");

    private static final String SELECT = """
            SELECT s.solicitud_id, s.motivo, s.nombre, s.empresa, s.telefono, s.correo, s.empleados, s.mensaje,
                   s.estado, s.nota, s.correo_enviado, s.creada_en, s.actualizada_en, p.nombre AS actualizada_por
            FROM solicitud_contacto s
            LEFT JOIN plataforma_admin p ON p.admin_id = s.actualizada_por
            """;

    private static final RowMapper<SolicitudConsolaDto> FILA = (rs, i) -> new SolicitudConsolaDto(
            rs.getLong("solicitud_id"), rs.getString("motivo"), rs.getString("nombre"), rs.getString("empresa"),
            rs.getString("telefono"), rs.getString("correo"), rs.getString("empleados"), rs.getString("mensaje"),
            rs.getString("estado"), rs.getString("nota"), rs.getBoolean("correo_enviado"),
            rs.getObject("creada_en", OffsetDateTime.class), rs.getObject("actualizada_en", OffsetDateTime.class),
            rs.getString("actualizada_por"));

    private final JdbcTemplate jdbc;

    /** Todas las que se conservan (máximo 12 meses), las más recientes primero. */
    public List<SolicitudConsolaDto> listar() {
        return jdbc.query(SELECT + " ORDER BY s.creada_en DESC LIMIT 2000", FILA);
    }

    public int nuevas() {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM solicitud_contacto WHERE estado = 'NUEVA'", Integer.class);
        return n == null ? 0 : n;
    }

    /** Resultado de un cambio: la solicitud como quedó y una línea para la actividad de la consola. */
    public record Cambio(SolicitudConsolaDto solicitud, String accion, String detalle) {
    }

    public Cambio actualizar(Long id, SolicitudCambio c, Long adminId) {
        SolicitudConsolaDto antes = buscar(id);
        String estado = antes.estado();
        String nota = antes.nota();
        if (c.estado() != null) {
            estado = c.estado().strip().toUpperCase();
            if (!ESTADOS.containsKey(estado)) {
                throw BusinessException.badRequest("Estado no válido.");
            }
        }
        if (c.nota() != null) {
            nota = ContactoService.texto(c.nota(), 2000);
            if (nota.isEmpty()) {
                nota = null;
            }
        }
        boolean cambiaEstado = !estado.equals(antes.estado());
        boolean cambiaNota = !java.util.Objects.equals(nota, antes.nota());
        if (!cambiaEstado && !cambiaNota) {
            return new Cambio(antes, null, null);
        }
        jdbc.update("""
                UPDATE solicitud_contacto SET estado = ?, nota = ?, actualizada_en = now(), actualizada_por = ?
                WHERE solicitud_id = ?""", estado, nota, adminId, id);
        SolicitudConsolaDto despues = buscar(id);
        String accion = cambiaEstado ? "SOLICITUD_ESTADO" : "SOLICITUD_NOTA";
        String detalle = antes.empresa() + (cambiaEstado
                ? " · " + ESTADOS.get(antes.estado()) + " → " + ESTADOS.get(estado)
                : " · nota interna");
        return new Cambio(despues, accion, detalle);
    }

    private SolicitudConsolaDto buscar(Long id) {
        return jdbc.query(SELECT + " WHERE s.solicitud_id = ?", FILA, id).stream().findFirst()
                .orElseThrow(() -> BusinessException.notFound("La solicitud ya no existe."));
    }
}
