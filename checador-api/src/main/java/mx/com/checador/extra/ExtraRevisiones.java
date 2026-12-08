package mx.com.checador.extra;

import lombok.RequiredArgsConstructor;
import mx.com.checador.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.Optional;

/**
 * Lectura de la aprobación de horas extra para el cálculo de jornadas (sin depender del servicio de jornadas,
 * que a su vez se usa al revisar).
 */
@Component
@RequiredArgsConstructor
public class ExtraRevisiones {

    private final JdbcTemplate jdbc;

    public record Revision(int minutosCalculados, int minutosAprobados, String estado) {
    }

    /** Estado y minutos aprobados de un día, según la extra calculada ahora. */
    public record Resultado(String estado, Integer aprobados) {
        static final Resultado SIN_APROBACION = new Resultado(null, null);
    }

    public boolean requiereAprobacion() {
        Boolean r = jdbc.queryForObject("SELECT extra_requiere_aprobacion FROM empresa WHERE empresa_id = ?",
                Boolean.class, TenantContext.require());
        return Boolean.TRUE.equals(r);
    }

    public Optional<Revision> de(Long empleadoId, LocalDate fecha) {
        return jdbc.query("""
                SELECT minutos_calculados, minutos_aprobados, estado FROM extra_revision
                WHERE empleado_id = ? AND fecha = ?
                """, (rs, i) -> new Revision(rs.getInt("minutos_calculados"), rs.getInt("minutos_aprobados"),
                rs.getString("estado")), empleadoId, fecha).stream().findFirst();
    }

    /**
     * Sin aprobación o sin extra: sin estado. Con revisión hecha sobre los mismos minutos: lo que se decidió.
     * Si la extra cambió desde la revisión (por una corrección), vuelve a quedar por aprobar.
     */
    public Resultado para(Long empleadoId, LocalDate fecha, int extra) {
        if (extra <= 0 || !requiereAprobacion()) {
            return Resultado.SIN_APROBACION;
        }
        return de(empleadoId, fecha)
                .filter(r -> r.minutosCalculados() == extra)
                .map(r -> new Resultado(r.estado(), r.minutosAprobados()))
                .orElse(new Resultado("POR_APROBAR", null));
    }
}
