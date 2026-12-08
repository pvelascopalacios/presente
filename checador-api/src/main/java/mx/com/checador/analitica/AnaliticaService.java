package mx.com.checador.analitica;

import lombok.RequiredArgsConstructor;
import mx.com.checador.analitica.AnaliticaDtos.*;
import mx.com.checador.fiscal.FiscalService;
import mx.com.checador.security.AlcanceService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Analítica de asistencia. Todo sale de jornada_dia, que ya trae los retardos con la tolerancia del turno del día
 * (también en roles rotativos), las faltas (los días cubiertos por una incidencia aprobada quedan como INCIDENCIA,
 * no como falta) y las horas extra. Solo cuenta meses cerrados.
 * Un usuario con alcance limitado ve solo a su gente; nadie se ve a sí mismo.
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class AnaliticaService {

    private static final ZoneId MX = ZoneId.of("America/Mexico_City");
    private static final int PERSONAS_A_REVISAR = 10;

    /** Días con entrada y turno: la base de la puntualidad. */
    private static final String CON_ENTRADA = "j.estado IN ('COMPLETA','EN_CURSO','SIN_SALIDA') AND j.turno_id IS NOT NULL";

    private static final String METRICAS = """
            count(DISTINCT j.empleado_id)                                          AS personas,
            count(*) FILTER (WHERE %1$s)                                           AS con_entrada,
            count(*) FILTER (WHERE %1$s AND j.minutos_retardo = 0)                 AS puntuales,
            count(*) FILTER (WHERE j.minutos_retardo > 0)                          AS retardos,
            count(*) FILTER (WHERE j.estado = 'FALTA')                             AS faltas,
            coalesce(sum(j.minutos_extra), 0)                                      AS minutos_extra,
            count(DISTINCT j.empleado_id) FILTER (WHERE j.minutos_extra > 0)       AS personas_extra
            """.formatted(CON_ENTRADA);

    private final AlcanceService alcance;
    private final FiscalService fiscal;
    private final JdbcTemplate jdbc;

    public AnaliticaDto ver(Filtro f) {
        YearMonth ultimo = YearMonth.now(MX).minusMonths(1);
        YearMonth primero = switch (f.periodo()) {
            case ULTIMOS_6 -> ultimo.minusMonths(5);
            case ULTIMOS_12 -> ultimo.minusMonths(11);
            case ANIO -> YearMonth.of(ultimo.getYear(), 1);
        };
        LocalDate desde = primero.atDay(1);
        LocalDate hasta = ultimo.atEndOfMonth();
        Agrupar agrupar = f.agrupar() == null ? Agrupar.SUCURSAL : f.agrupar();

        Optional<Set<Long>> gente = gente(f);
        if (gente.isPresent() && gente.get().isEmpty()) {
            List<MesDto> vacios = new ArrayList<>();
            for (YearMonth m = primero; !m.isAfter(ultimo); m = m.plusMonths(1)) {
                vacios.add(vacio(m));
            }
            return new AnaliticaDto(desde, hasta, agrupar.name(),
                    new ResumenDto(vacio(ultimo), vacio(ultimo.minusMonths(1))), vacios, List.of(), List.of(), List.of());
        }

        // Meses (uno antes del periodo, para comparar el primero si hiciera falta).
        Where w = where(f, gente, primero.minusMonths(1).atDay(1), hasta);
        Map<String, MesDto> porMes = new HashMap<>();
        jdbc.query("SELECT to_char(j.fecha, 'YYYY-MM') AS mes, " + METRICAS
                        + " FROM jornada_dia j JOIN empleado e ON e.empleado_id = j.empleado_id"
                        + w.sql + " GROUP BY 1",
                rs -> {
                    MesDto m = mes(rs, rs.getString("mes"));
                    porMes.put(m.mes(), m);
                }, w.args.toArray());
        List<MesDto> meses = new ArrayList<>();
        for (YearMonth m = primero; !m.isAfter(ultimo); m = m.plusMonths(1)) {
            meses.add(porMes.getOrDefault(m.toString(), vacio(m)));
        }
        ResumenDto resumen = new ResumenDto(porMes.getOrDefault(ultimo.toString(), vacio(ultimo)),
                porMes.getOrDefault(ultimo.minusMonths(1).toString(), vacio(ultimo.minusMonths(1))));

        // Comparativo del último mes.
        Where wm = where(f, gente, ultimo.atDay(1), hasta);
        String grupoSql = agrupar == Agrupar.SUCURSAL
                ? "SELECT j.sucursal_id AS id, s.nombre AS nombre, " + METRICAS
                  + " FROM jornada_dia j JOIN empleado e ON e.empleado_id = j.empleado_id"
                  + " LEFT JOIN sucursal s ON s.sucursal_id = j.sucursal_id" + wm.sql + " GROUP BY 1, 2"
                : "SELECT e.area_id AS id, coalesce(a.nombre, 'Sin área') AS nombre, " + METRICAS
                  + " FROM jornada_dia j JOIN empleado e ON e.empleado_id = j.empleado_id"
                  + " LEFT JOIN area a ON a.area_id = e.area_id" + wm.sql + " GROUP BY 1, 2";
        List<GrupoDto> grupos = jdbc.query(grupoSql, (rs, i) -> {
            MesDto m = mes(rs, null);
            long id = rs.getLong("id");
            return new GrupoDto(rs.wasNull() ? null : id, rs.getString("nombre"), m.personas(), m.puntualidad(),
                    m.retardos(), m.faltas(), m.minutosExtra());
        }, wm.args.toArray());
        grupos = grupos.stream()
                .sorted(Comparator.comparing(GrupoDto::nombre, String.CASE_INSENSITIVE_ORDER))
                .toList();

        // Cuándo llegan tarde: todo el periodo, por día y hora de entrada del turno.
        Where wp = where(f, gente, desde, hasta);
        List<CeldaDto> mapa = jdbc.query("""
                SELECT extract(isodow FROM j.fecha)::int AS dia, extract(hour FROM t.hora_entrada)::int AS hora,
                       count(*) AS retardos
                FROM jornada_dia j
                JOIN empleado e ON e.empleado_id = j.empleado_id
                JOIN turno t ON t.turno_id = j.turno_id
                """ + wp.sql + " AND j.minutos_retardo > 0 GROUP BY 1, 2 ORDER BY 1, 2",
                (rs, i) -> new CeldaDto(rs.getInt("dia"), rs.getInt("hora"), rs.getInt("retardos")),
                wp.args.toArray());

        // Personas a revisar en el último mes.
        List<PersonaDto> personas = jdbc.query("""
                SELECT e.empleado_id, e.numero_empleado,
                       trim(e.nombre || ' ' || e.apellido_paterno || ' ' || coalesce(e.apellido_materno, '')) AS nombre,
                       s.nombre AS sucursal,
                       count(*) FILTER (WHERE j.minutos_retardo > 0) AS retardos,
                       count(*) FILTER (WHERE j.estado = 'FALTA')    AS faltas,
                       coalesce(sum(j.minutos_retardo), 0)           AS minutos_retardo
                FROM jornada_dia j
                JOIN empleado e ON e.empleado_id = j.empleado_id
                LEFT JOIN sucursal s ON s.sucursal_id = e.sucursal_id
                """ + wm.sql + """
                 GROUP BY e.empleado_id, e.numero_empleado, e.nombre, e.apellido_paterno, e.apellido_materno, s.nombre
                HAVING count(*) FILTER (WHERE j.minutos_retardo > 0) > 0 OR count(*) FILTER (WHERE j.estado = 'FALTA') > 0
                ORDER BY count(*) FILTER (WHERE j.estado = 'FALTA') * 2 + count(*) FILTER (WHERE j.minutos_retardo > 0) DESC,
                         sum(j.minutos_retardo) DESC, e.apellido_paterno
                LIMIT %d
                """.formatted(PERSONAS_A_REVISAR),
                (rs, i) -> new PersonaDto(rs.getLong("empleado_id"), rs.getString("numero_empleado"),
                        rs.getString("nombre"), rs.getString("sucursal"), rs.getInt("retardos"), rs.getInt("faltas"),
                        rs.getInt("minutos_retardo")),
                wm.args.toArray());

        return new AnaliticaDto(desde, hasta, agrupar.name(), resumen, meses, grupos, mapa, personas);
    }

    // ------------------------------------------------------------------

    /** Los empleados que entran: alcance del usuario y razón social o registro patronal. Vacío = todos. */
    private Optional<Set<Long>> gente(Filtro f) {
        Optional<Set<Long>> visibles = alcance.empleados();
        Optional<Set<Long>> fiscales = fiscal.filtro(f.razonSocialId(), f.registroPatronalId());
        if (visibles.isEmpty()) {
            return fiscales;
        }
        if (fiscales.isEmpty()) {
            return visibles;
        }
        Set<Long> ambos = new HashSet<>(visibles.get());
        ambos.retainAll(fiscales.get());
        return Optional.of(ambos);
    }

    private record Where(String sql, List<Object> args) {
    }

    private static Where where(Filtro f, Optional<Set<Long>> gente, LocalDate desde, LocalDate hasta) {
        StringBuilder sb = new StringBuilder(" WHERE j.fecha BETWEEN ? AND ?");
        List<Object> args = new ArrayList<>(List.of(desde, hasta));
        if (f.sucursalId() != null) {
            sb.append(" AND j.sucursal_id = ?");
            args.add(f.sucursalId());
        }
        if (f.areaId() != null) {
            sb.append(" AND e.area_id = ?");
            args.add(f.areaId());
        }
        if (gente.isPresent()) {
            sb.append(" AND j.empleado_id = ANY (?::bigint[])");
            args.add(gente.get().stream().map(String::valueOf).collect(Collectors.joining(",", "{", "}")));
        }
        return new Where(sb.toString(), args);
    }

    private static MesDto mes(ResultSet rs, String mes) throws SQLException {
        int conEntrada = rs.getInt("con_entrada");
        int puntuales = rs.getInt("puntuales");
        return new MesDto(mes, rs.getInt("personas"), conEntrada, puntuales, porcentaje(puntuales, conEntrada),
                rs.getInt("retardos"), rs.getInt("faltas"), rs.getInt("minutos_extra"), rs.getInt("personas_extra"));
    }

    private static MesDto vacio(YearMonth m) {
        return new MesDto(m.toString(), 0, 0, 0, null, 0, 0, 0, 0);
    }

    private static Double porcentaje(int parte, int total) {
        return total == 0 ? null : Math.round(parte * 1000.0 / total) / 10.0;
    }
}
