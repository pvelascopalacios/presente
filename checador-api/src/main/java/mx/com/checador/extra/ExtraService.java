package mx.com.checador.extra;

import lombok.RequiredArgsConstructor;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.extra.ExtraDtos.*;
import mx.com.checador.security.AlcanceService;
import mx.com.checador.security.CurrentUser;
import mx.com.checador.security.CurrentUserService;
import mx.com.checador.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Aprobación de horas extra, como en las suites de nómina: el sistema calcula la extra real, queda por aprobar
 * y el jefe la aprueba completa, en parte o no la autoriza. A nómina solo pasa lo aprobado. El tiempo real
 * de entrada y salida no cambia (el registro de jornada es el mismo).
 */
@Service
@Transactional
@RequiredArgsConstructor
public class ExtraService {

    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");
    private static final int MAX_DIAS_CONSULTA = 93;

    private final JdbcTemplate jdbc;
    private final AlcanceService alcance;
    private final CurrentUserService currentUser;
    private final BitacoraService bitacora;
    private final mx.com.checador.kiosco.ZonaHorariaService zonas;

    @Transactional(readOnly = true)
    public ConfiguracionDto configuracion() {
        Boolean r = jdbc.queryForObject("SELECT extra_requiere_aprobacion FROM empresa WHERE empresa_id = ?",
                Boolean.class, TenantContext.require());
        return new ConfiguracionDto(Boolean.TRUE.equals(r));
    }

    /**
     * Al activarla, la extra desde el lunes de esta semana queda por aprobar (lo anterior ya se pagó como
     * siempre). Al quitarla, desde ese lunes vuelve a pagarse toda; lo ya revisado queda en el historial.
     */
    public ConfiguracionDto guardar(boolean requiere) {
        boolean antes = configuracion().requiereAprobacion();
        if (antes == requiere) {
            return configuracion();
        }
        Long empresa = TenantContext.require();
        jdbc.update("UPDATE empresa SET extra_requiere_aprobacion = ? WHERE empresa_id = ?", requiere, empresa);
        LocalDate lunes = LocalDate.now(zonas.deEmpresa(empresa)).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        if (requiere) {
            jdbc.update("""
                    UPDATE jornada_dia j
                       SET extra_estado = coalesce(
                               (SELECT r.estado FROM extra_revision r
                                 WHERE r.empleado_id = j.empleado_id AND r.fecha = j.fecha
                                   AND r.minutos_calculados = j.minutos_extra), 'POR_APROBAR'),
                           minutos_extra_aprobados = (SELECT r.minutos_aprobados FROM extra_revision r
                                 WHERE r.empleado_id = j.empleado_id AND r.fecha = j.fecha
                                   AND r.minutos_calculados = j.minutos_extra)
                     WHERE j.fecha >= ? AND j.minutos_extra > 0
                    """, lunes);
        } else {
            jdbc.update("""
                    UPDATE jornada_dia SET extra_estado = NULL, minutos_extra_aprobados = NULL
                     WHERE fecha >= ? AND extra_estado IS NOT NULL
                    """, lunes);
        }
        bitacora.registrar("EXTRA_APROBACION_CONFIG", "empresa", empresa, Map.of("requiereAprobacion", antes),
                Map.of("requiereAprobacion", requiere));
        return configuracion();
    }

    /** Días con extra en el rango. pendientes = solo los que esperan revisión. Respeta el alcance del usuario. */
    @Transactional(readOnly = true)
    public List<DiaExtraDto> listar(LocalDate desde, LocalDate hasta, boolean pendientes) {
        if (hasta.isBefore(desde) || desde.plusDays(MAX_DIAS_CONSULTA).isBefore(hasta)) {
            throw BusinessException.badRequest("Elige un rango de hasta 3 meses.");
        }
        Optional<Set<Long>> ver = alcance.empleados();
        List<Object> args = new ArrayList<>(List.of(desde, hasta));
        String filtro = "";
        if (ver.isPresent()) {
            filtro = " AND j.empleado_id = ANY (?::bigint[])";
            args.add("{" + String.join(",", ver.get().stream().map(String::valueOf).toList()) + "}");
        }
        return jdbc.query("""
                SELECT j.empleado_id, e.numero_empleado,
                       trim(e.nombre || ' ' || e.apellido_paterno || ' ' || coalesce(e.apellido_materno, '')) AS nombre,
                       j.fecha, t.nombre AS turno, j.entrada, j.salida, j.minutos_extra, j.extra_estado,
                       j.minutos_extra_aprobados, s.zona_horaria,
                       r.motivo, r.revisado_en, r.minutos_calculados, u.correo AS revisado_por
                FROM jornada_dia j
                JOIN empleado e ON e.empleado_id = j.empleado_id
                LEFT JOIN turno t ON t.turno_id = j.turno_id
                LEFT JOIN sucursal s ON s.sucursal_id = j.sucursal_id
                LEFT JOIN extra_revision r ON r.empleado_id = j.empleado_id AND r.fecha = j.fecha
                LEFT JOIN usuario u ON u.usuario_id = r.revisado_por
                WHERE j.fecha BETWEEN ? AND ? AND j.minutos_extra > 0 AND j.extra_estado IS NOT NULL
                """ + (pendientes ? " AND j.extra_estado = 'POR_APROBAR'" : " AND j.extra_estado <> 'POR_APROBAR'")
                + filtro + " ORDER BY j.fecha, nombre", (rs, i) -> {
            String zh = rs.getString("zona_horaria");
            ZoneId z = zh == null ? zonas.deEmpresa(TenantContext.require()) : ZoneId.of(zh);
            Timestamp en = rs.getTimestamp("entrada");
            Timestamp sa = rs.getTimestamp("salida");
            Timestamp rev = rs.getTimestamp("revisado_en");
            String estado = rs.getString("extra_estado");
            int extra = rs.getInt("minutos_extra");
            Integer calc = (Integer) rs.getObject("minutos_calculados", Integer.class);
            boolean vigente = calc != null && calc == extra;
            return new DiaExtraDto(rs.getLong("empleado_id"), rs.getString("numero_empleado"), rs.getString("nombre"),
                    rs.getObject("fecha", LocalDate.class), rs.getString("turno"),
                    en == null ? null : HORA.format(en.toInstant().atZone(z)),
                    sa == null ? null : HORA.format(sa.toInstant().atZone(z)), extra, estado,
                    (Integer) rs.getObject("minutos_extra_aprobados", Integer.class),
                    vigente ? rs.getString("motivo") : null, vigente ? rs.getString("revisado_por") : null,
                    vigente && rev != null ? rev.toInstant() : null,
                    calc != null && !vigente ? calc : null);
        }, args.toArray());
    }

    /** Aprueba, aprueba en parte o no autoriza. Lo que no está en su alcance o ya no tiene extra se omite. */
    public ResultadoRevisionDto revisar(RevisarRequest req) {
        if (!configuracion().requiereAprobacion()) {
            throw BusinessException.unprocessable("La aprobación de horas extra está apagada en Configuración.");
        }
        CurrentUser yo = currentUser.requerido();
        Long miEmpleado = jdbc.query("SELECT empleado_id FROM usuario WHERE usuario_id = ?",
                (rs, i) -> (Long) rs.getObject("empleado_id", Long.class), yo.usuarioId()).stream()
                .findFirst().orElse(null);
        int hechos = 0;
        List<String> omitidos = new ArrayList<>();
        for (RevisionItem it : req.dias()) {
            String dia = it.fecha().toString();
            if (!alcance.ve(it.empleadoId())) {
                omitidos.add(dia + ": no está a tu cargo.");
                continue;
            }
            if (it.empleadoId().equals(miEmpleado)) {
                omitidos.add(dia + ": no puedes aprobar tu propia extra.");
                continue;
            }
            Integer extra = jdbc.query("""
                    SELECT minutos_extra FROM jornada_dia
                    WHERE empleado_id = ? AND fecha = ? AND minutos_extra > 0 AND extra_estado IS NOT NULL
                    """, (rs, i) -> rs.getInt(1), it.empleadoId(), it.fecha()).stream().findFirst().orElse(null);
            if (extra == null) {
                omitidos.add(dia + ": ese día ya no tiene horas extra.");
                continue;
            }
            int aprobados = Math.min(it.minutosAprobados(), extra);
            String estado = aprobados == extra ? "APROBADA" : aprobados == 0 ? "NO_AUTORIZADA" : "PARCIAL";
            String motivo = it.motivo() == null || it.motivo().isBlank() ? null : it.motivo().trim();
            if (!"APROBADA".equals(estado) && motivo == null) {
                omitidos.add(dia + ": indica el motivo para no autorizar o recortar.");
                continue;
            }
            jdbc.update("""
                    INSERT INTO extra_revision (empresa_id, empleado_id, fecha, minutos_calculados, minutos_aprobados,
                                                estado, motivo, revisado_por)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT (empresa_id, empleado_id, fecha) DO UPDATE
                       SET minutos_calculados = excluded.minutos_calculados,
                           minutos_aprobados = excluded.minutos_aprobados, estado = excluded.estado,
                           motivo = excluded.motivo, revisado_por = excluded.revisado_por, revisado_en = now()
                    """, TenantContext.require(), it.empleadoId(), it.fecha(), extra, aprobados, estado, motivo,
                    yo.usuarioId());
            jdbc.update("""
                    UPDATE jornada_dia SET extra_estado = ?, minutos_extra_aprobados = ?
                    WHERE empleado_id = ? AND fecha = ?
                    """, estado, aprobados, it.empleadoId(), it.fecha());
            bitacora.registrar("EXTRA_REVISADA", "jornada_dia", it.empleadoId() + ":" + it.fecha(),
                    Map.of("minutosExtra", extra),
                    motivo == null ? Map.of("estado", estado, "minutosAprobados", aprobados)
                            : Map.of("estado", estado, "minutosAprobados", aprobados, "motivo", motivo));
            hechos++;
        }
        return new ResultadoRevisionDto(hechos, omitidos);
    }
}
