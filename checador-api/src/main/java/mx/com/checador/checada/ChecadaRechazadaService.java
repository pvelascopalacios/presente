package mx.com.checador.checada;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.checada.dto.AtenderRechazoRequest;
import mx.com.checador.checada.dto.ChecadaRechazadaDto;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.empleado.Empleado;
import mx.com.checador.domain.empleado.EmpleadoRepository;
import mx.com.checador.kiosco.ZonaHorariaService;
import mx.com.checador.security.CurrentUserService;
import mx.com.checador.security.DispositivoPrincipal;
import mx.com.checador.storage.FotoStorage;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Checadas sin conexión que el servidor rechazó al sincronizar. La tablet las descarta (no tiene caso
 * reintentarlas), así que aquí queda la evidencia para que RH las corrija o descarte con nota.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChecadaRechazadaService {

    private static final DateTimeFormatter LOCAL = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");
    private static final DateTimeFormatter RUTA_FECHA = DateTimeFormatter.ofPattern("yyyy/MM");
    private static final Duration VIGENCIA_FOTO = Duration.ofMinutes(10);
    private static final int MAX_FOTO_BYTES = 2 * 1024 * 1024;

    private final JdbcTemplate jdbc;
    private final EmpleadoRepository empleados;
    private final ZonaHorariaService zonas;
    private final FotoStorage fotos;
    private final BitacoraService bitacora;
    private final CurrentUserService currentUser;

    /**
     * Guarda el rechazo. Se llama después de que falló la checada, en su propia transacción.
     * Nunca lanza: si algo sale mal, la tablet igual recibe el error original de la checada.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void registrar(DispositivoPrincipal d, String metodo, UUID offlineUuid, Long empleadoId,
                          String numeroEmpleado, OffsetDateTime tsDispositivo, BusinessException causa, byte[] foto) {
        try {
            Optional<Empleado> e = empleadoId != null
                    ? empleados.findById(empleadoId)
                    : Optional.ofNullable(numeroEmpleado).flatMap(n -> empleados.porNumero(n.trim()));
            String numero = e.map(Empleado::getNumeroEmpleado).orElse(numeroEmpleado);

            String llave = null;
            if (esJpeg(foto)) {
                ZoneId zona = zonas.deSucursal(d.sucursalId());
                llave = "empresa/" + d.empresaId() + "/rechazadas/"
                        + RUTA_FECHA.format(tsDispositivo.toInstant().atZone(zona)) + "/" + offlineUuid + ".jpg";
                try {
                    fotos.guardarJpeg(llave, foto);
                } catch (RuntimeException ex) {
                    log.warn("No se pudo guardar la foto de la checada rechazada {}: {}", offlineUuid, ex.getMessage());
                    llave = null;
                }
            }

            int n = jdbc.update("""
                    INSERT INTO checada_rechazada (empresa_id, sucursal_id, dispositivo_id, offline_uuid, metodo,
                        empleado_id, numero_empleado, ts_dispositivo, motivo, status_http, foto_s3_key)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT (empresa_id, offline_uuid) DO NOTHING
                    """,
                    d.empresaId(), d.sucursalId(), d.dispositivoId(), offlineUuid, metodo,
                    e.map(Empleado::getEmpleadoId).orElse(null), numero,
                    Timestamp.from(tsDispositivo.toInstant()), causa.getMessage(), causa.getStatus().value(), llave);
            if (n > 0) {
                bitacora.registrar("CHECADA_SIN_CONEXION_RECHAZADA", "checada_rechazada", offlineUuid, null,
                        Map.of("dispositivo", d.codigo(), "metodo", metodo, "motivo", causa.getMessage(),
                                "numeroEmpleado", numero == null ? "" : numero));
            }
        } catch (RuntimeException ex) {
            log.error("No se pudo guardar la checada rechazada {}", offlineUuid, ex);
        }
    }

    @Transactional(readOnly = true)
    public List<ChecadaRechazadaDto> listar(String estado) {
        return jdbc.query("""
                SELECT r.checada_rechazada_id, r.metodo, r.empleado_id, r.numero_empleado, r.sucursal_id,
                       s.nombre AS sucursal, d.codigo AS dispositivo, r.ts_dispositivo, r.motivo, r.foto_s3_key,
                       r.estado, r.nota, r.atendida_en,
                       concat_ws(' ', e.nombre, e.apellido_paterno, e.apellido_materno) AS empleado
                FROM checada_rechazada r
                JOIN sucursal s ON s.empresa_id = r.empresa_id AND s.sucursal_id = r.sucursal_id
                JOIN dispositivo d ON d.empresa_id = r.empresa_id AND d.dispositivo_id = r.dispositivo_id
                LEFT JOIN empleado e ON e.empresa_id = r.empresa_id AND e.empleado_id = r.empleado_id
                WHERE (?::text IS NULL OR r.estado = ?)
                ORDER BY r.ts_dispositivo DESC
                LIMIT 200
                """, (rs, i) -> {
            Instant ts = rs.getTimestamp("ts_dispositivo").toInstant();
            ZoneId zona = zonas.deSucursal(rs.getLong("sucursal_id"));
            Timestamp atendida = rs.getTimestamp("atendida_en");
            String llave = rs.getString("foto_s3_key");
            String nombre = rs.getString("empleado");
            return new ChecadaRechazadaDto(
                    rs.getLong("checada_rechazada_id"),
                    rs.getString("metodo"),
                    (Long) rs.getObject("empleado_id", Long.class),
                    nombre == null || nombre.isBlank() ? null : nombre,
                    rs.getString("numero_empleado"),
                    rs.getString("sucursal"),
                    rs.getString("dispositivo"),
                    ts,
                    LOCAL.format(ts.atZone(zona)),
                    rs.getString("motivo"),
                    llave == null ? null : fotos.urlTemporal(llave, VIGENCIA_FOTO),
                    rs.getString("estado"),
                    rs.getString("nota"),
                    atendida == null ? null : atendida.toInstant());
        }, estado, estado);
    }

    @Transactional(readOnly = true)
    public int pendientes() {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM checada_rechazada WHERE estado = 'PENDIENTE'", Integer.class);
        return n == null ? 0 : n;
    }

    @Transactional
    public void atender(Long id, AtenderRechazoRequest req) {
        String nota = req.nota() == null ? null : req.nota().trim();
        if ("DESCARTADA".equals(req.estado()) && (nota == null || nota.length() < 5)) {
            throw BusinessException.badRequest("Para descartarla, explica el motivo (al menos 5 caracteres).");
        }
        Long usuarioId = currentUser.requerido().usuarioId();
        int n = jdbc.update("""
                UPDATE checada_rechazada
                SET estado = ?, nota = ?, atendida_por = ?, atendida_en = now()
                WHERE checada_rechazada_id = ? AND estado = 'PENDIENTE'
                """, req.estado(), nota == null || nota.isEmpty() ? null : nota, usuarioId, id);
        if (n == 0) {
            Integer existe = jdbc.queryForObject("SELECT count(*) FROM checada_rechazada WHERE checada_rechazada_id = ?",
                    Integer.class, id);
            throw existe == null || existe == 0
                    ? BusinessException.notFound("La checada rechazada no existe.")
                    : BusinessException.conflict("Esta checada rechazada ya fue atendida.");
        }
        bitacora.registrar("CHECADA_RECHAZADA_" + req.estado(), "checada_rechazada", id, null,
                Map.of("estado", req.estado(), "nota", nota == null ? "" : nota));
    }

    private static boolean esJpeg(byte[] foto) {
        return foto != null && foto.length >= 3 && foto.length <= MAX_FOTO_BYTES
                && (foto[0] & 0xFF) == 0xFF && (foto[1] & 0xFF) == 0xD8 && (foto[2] & 0xFF) == 0xFF;
    }
}
