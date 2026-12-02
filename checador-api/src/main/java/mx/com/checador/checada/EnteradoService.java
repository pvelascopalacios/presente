package mx.com.checador.checada;

import lombok.RequiredArgsConstructor;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.checada.dto.CorreccionAvisoDto;
import mx.com.checador.checada.dto.DesacuerdoDto;
import mx.com.checador.common.BusinessException;
import mx.com.checador.security.CurrentUserService;
import mx.com.checador.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * El trabajador se entera de las correcciones a su hora: la tablet se las muestra después de checar y
 * responde si está de acuerdo. La respuesta no cambia la corrección; un desacuerdo queda para que RH lo aclare.
 * Así la corrección también queda acordada (art. 132 fr. XXXIV LFT, prueba plena).
 */
@Service
@Transactional
@RequiredArgsConstructor
public class EnteradoService {

    /** Respuestas aceptadas hasta estos minutos después de checar en esa tablet. */
    private static final int MINUTOS_PARA_RESPONDER = 10;
    private static final int MAX_POR_CHECADA = 5;
    private static final DateTimeFormatter DIA = DateTimeFormatter.ofPattern("dd/MM");
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("H:mm");

    private final JdbcTemplate jdbc;
    private final CurrentUserService currentUser;
    private final BitacoraService bitacora;

    /** Correcciones aplicadas al trabajador que todavía no ha visto (máx. 5, las más antiguas primero). */
    @Transactional(readOnly = true)
    public List<CorreccionAvisoDto> pendientes(Long empleadoId, ZoneId zona) {
        return jdbc.query(SELECT_BASE + """
                WHERE cc.empleado_id = ? AND cc.estado = 'APROBADA' AND cc.resuelto_en >= enterado_desde()
                  AND NOT EXISTS (SELECT 1 FROM correccion_enterado ce WHERE ce.checada_correccion_id = cc.checada_correccion_id)
                  AND NOT (cc.tipo = 'ANULACION' AND EXISTS (
                        SELECT 1 FROM checada_correccion x
                        WHERE x.reemplaza_checada_id = cc.checada_id AND x.estado = 'APROBADA'))
                ORDER BY cc.resuelto_en, cc.checada_correccion_id
                LIMIT ?
                """, (rs, i) -> aviso(rs, zona), empleadoId, MAX_POR_CHECADA);
    }

    /** Respuesta desde la tablet. Solo si el trabajador acaba de checar en esa misma tablet. */
    public void responder(Long dispositivoId, Long correccionId, Long empleadoId, boolean deAcuerdo) {
        Boolean suya = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM checada_correccion
                               WHERE checada_correccion_id = ? AND empleado_id = ? AND estado = 'APROBADA')
                """, Boolean.class, correccionId, empleadoId);
        if (!Boolean.TRUE.equals(suya)) {
            throw BusinessException.notFound("No encontramos esa corrección.");
        }
        Boolean presente = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM checada
                               WHERE empleado_id = ? AND dispositivo_id = ?
                                 AND ts_servidor >= now() - make_interval(mins => ?))
                """, Boolean.class, empleadoId, dispositivoId, MINUTOS_PARA_RESPONDER);
        if (!Boolean.TRUE.equals(presente)) {
            throw BusinessException.unprocessable("Vuelve a checar para responder.");
        }
        int n = jdbc.update("""
                INSERT INTO correccion_enterado (checada_correccion_id, empresa_id, empleado_id, de_acuerdo, dispositivo_id)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (checada_correccion_id) DO NOTHING
                """, correccionId, TenantContext.require(), empleadoId, deAcuerdo, dispositivoId);
        if (n > 0) {
            bitacora.registrar(null, deAcuerdo ? "CORRECCION_ACEPTADA" : "CORRECCION_OBJETADA",
                    "checada_correccion", correccionId, null, Map.of("empleadoId", empleadoId, "dispositivoId", dispositivoId));
        }
    }

    /** Desacuerdos que RH no ha aclarado. */
    @Transactional(readOnly = true)
    public List<DesacuerdoDto> desacuerdos() {
        Map<Long, ZoneId> zonas = new HashMap<>();
        return jdbc.query(SELECT_BASE + """
                JOIN correccion_enterado ce ON ce.checada_correccion_id = cc.checada_correccion_id
                WHERE NOT ce.de_acuerdo AND ce.aclarado_en IS NULL
                ORDER BY ce.respondido_en
                """, (rs, i) -> {
            ZoneId zona = zonas.computeIfAbsent(rs.getLong("empleado_id"), k -> zonaDe(rs));
            CorreccionAvisoDto a = aviso(rs, zona);
            return new DesacuerdoDto(a.correccionId(), rs.getLong("empleado_id"), rs.getString("empleado"),
                    rs.getString("numero_empleado"),
                    a.antes() + (a.despues() == null ? " (anulada)" : " → " + a.despues()),
                    a.motivo(), a.corrigio(), rs.getTimestamp("respondido_en").toInstant(), rs.getString("folio_nuevo"));
        });
    }

    public void aclarar(Long correccionId, String aclaracion) {
        int n = jdbc.update("""
                UPDATE correccion_enterado SET aclaracion = ?, aclarado_por = ?, aclarado_en = now()
                WHERE checada_correccion_id = ? AND NOT de_acuerdo AND aclarado_en IS NULL
                """, aclaracion.trim(), currentUser.requerido().usuarioId(), correccionId);
        if (n == 0) {
            throw BusinessException.conflict("Esa corrección no tiene un desacuerdo pendiente.");
        }
        bitacora.registrar("DESACUERDO_ACLARADO", "checada_correccion", correccionId, null, Map.of("aclaracion", aclaracion.trim()));
    }

    /** Estado del enterado por corrección: DE_ACUERDO, DESACUERDO, ACLARADO o PENDIENTE (las anteriores a V12, null). */
    @Transactional(readOnly = true)
    public Map<Long, String> estados(Collection<Long> correccionIds) {
        if (correccionIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> m = new HashMap<>();
        String ids = String.join(",", correccionIds.stream().map(String::valueOf).toList());
        jdbc.query("""
                SELECT cc.checada_correccion_id, cc.resuelto_en >= enterado_desde() AS aplica,
                       ce.de_acuerdo, ce.aclarado_en
                FROM checada_correccion cc
                LEFT JOIN correccion_enterado ce ON ce.checada_correccion_id = cc.checada_correccion_id
                WHERE cc.checada_correccion_id = ANY (string_to_array(?, ',')::bigint[])
                """, rs -> {
            String estado;
            if (rs.getObject("de_acuerdo") != null) {
                estado = rs.getBoolean("de_acuerdo") ? "DE_ACUERDO"
                        : rs.getTimestamp("aclarado_en") != null ? "ACLARADO" : "DESACUERDO";
            } else {
                estado = rs.getBoolean("aplica") ? "PENDIENTE" : null;
            }
            if (estado != null) {
                m.put(rs.getLong(1), estado);
            }
        }, ids);
        return m;
    }

    // -----------------------------------------------------------------

    private static final String SELECT_BASE = """
            SELECT cc.checada_correccion_id, cc.empleado_id, cc.tipo, cc.tipo_checada, cc.ts_propuesto, cc.motivo,
                   a.ts_checada AS anulada_ts, a.tipo AS anulada_tipo,
                   r.ts_checada AS reemplaza_ts, r.tipo AS reemplaza_tipo,
                   g.folio AS folio_nuevo,
                   u.rol, coalesce(u.nombre_mostrado, u.correo) AS corrigio,
                   concat_ws(' ', e.nombre, e.apellido_paterno, e.apellido_materno) AS empleado, e.numero_empleado,
                   coalesce(s.zona_horaria, em.zona_horaria) AS zona,
                   (SELECT respondido_en FROM correccion_enterado z WHERE z.checada_correccion_id = cc.checada_correccion_id) AS respondido_en
            FROM checada_correccion cc
            LEFT JOIN checada a ON a.checada_id = cc.checada_id
            LEFT JOIN checada r ON r.checada_id = cc.reemplaza_checada_id
            LEFT JOIN checada g ON g.correccion_id = cc.checada_correccion_id
            JOIN usuario u ON u.usuario_id = cc.solicitado_por
            JOIN empleado e ON e.empleado_id = cc.empleado_id
            JOIN sucursal s ON s.sucursal_id = e.sucursal_id
            JOIN empresa em ON em.empresa_id = e.empresa_id
            """;

    private static ZoneId zonaDe(ResultSet rs) {
        try {
            return ZoneId.of(rs.getString("zona"));
        } catch (SQLException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static CorreccionAvisoDto aviso(ResultSet rs, ZoneId zona) throws SQLException {
        String corrigio = switch (rs.getString("rol")) {
            case "ADMIN_RH" -> "Recursos Humanos";
            case "JEFE_AREA" -> "Tu jefe, con aprobación de Recursos Humanos";
            default -> rs.getString("corrigio");
        };
        Long id = rs.getLong("checada_correccion_id");
        String motivo = rs.getString("motivo");
        if ("ANULACION".equals(rs.getString("tipo"))) {
            return new CorreccionAvisoDto(id, "Se anuló una checada tuya",
                    texto(rs.getString("anulada_tipo"), rs.getTimestamp("anulada_ts"), zona), null, motivo, corrigio);
        }
        String nueva = texto(rs.getString("tipo_checada"), rs.getTimestamp("ts_propuesto"), zona);
        Timestamp antes = rs.getTimestamp("reemplaza_ts");
        if (antes == null) {
            return new CorreccionAvisoDto(id, "Se agregó una checada tuya", null, nueva, motivo, corrigio);
        }
        String anterior = texto(rs.getString("reemplaza_tipo"), antes, zona);
        ZonedDateTime n = rs.getTimestamp("ts_propuesto").toInstant().atZone(zona);
        ZonedDateTime v = antes.toInstant().atZone(zona);
        // Mismo día y mismo tipo: basta la hora nueva ("8:40" → "8:00").
        String despues = n.toLocalDate().equals(v.toLocalDate()) && Objects.equals(rs.getString("tipo_checada"), rs.getString("reemplaza_tipo"))
                ? HORA.format(n) : nueva;
        return new CorreccionAvisoDto(id, "Te corrigieron una checada", anterior, despues, motivo, corrigio);
    }

    private static String texto(String tipo, Timestamp ts, ZoneId zona) {
        if (ts == null) {
            return "—";
        }
        ZonedDateTime z = ts.toInstant().atZone(zona);
        return ("ENTRADA".equals(tipo) ? "Entrada" : "Salida") + " " + DIA.format(z) + " · " + HORA.format(z);
    }
}
