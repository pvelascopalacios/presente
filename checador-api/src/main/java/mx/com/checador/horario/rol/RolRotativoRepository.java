package mx.com.checador.horario.rol;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Roles rotativos, sus pasos y sus grupos (tablas de V21). Requiere la empresa ya fijada. */
@Repository
@RequiredArgsConstructor
public class RolRotativoRepository {

    public record Rol(Long rolId, String nombre, String tipo, boolean activo) {
    }

    /** turnoId null = descanso. */
    public record Paso(int posicion, Long turnoId) {
    }

    public record Grupo(Long grupoId, Long rolId, String nombre, LocalDate fechaInicio, boolean activo) {
    }

    private final JdbcTemplate jdbc;

    public List<Rol> roles() {
        return jdbc.query("SELECT rol_rotativo_id, nombre, tipo, activo FROM rol_rotativo ORDER BY activo DESC, lower(nombre)",
                (rs, i) -> new Rol(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getBoolean(4)));
    }

    public Optional<Rol> rol(Long rolId) {
        return jdbc.query("SELECT rol_rotativo_id, nombre, tipo, activo FROM rol_rotativo WHERE rol_rotativo_id = ?",
                (rs, i) -> new Rol(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getBoolean(4)), rolId).stream().findFirst();
    }

    public List<Paso> pasos(Long rolId) {
        return jdbc.query("SELECT posicion, turno_id FROM rol_paso WHERE rol_rotativo_id = ? ORDER BY posicion",
                (rs, i) -> new Paso(rs.getInt(1), rs.getObject(2, Long.class)), rolId);
    }

    public List<Grupo> grupos(Long rolId) {
        return jdbc.query("""
                SELECT rol_grupo_id, rol_rotativo_id, nombre, fecha_inicio, activo
                FROM rol_grupo WHERE rol_rotativo_id = ? ORDER BY activo DESC, lower(nombre)
                """, (rs, i) -> grupo(rs), rolId);
    }

    public Optional<Grupo> grupo(Long grupoId) {
        return jdbc.query("""
                SELECT rol_grupo_id, rol_rotativo_id, nombre, fecha_inicio, activo FROM rol_grupo WHERE rol_grupo_id = ?
                """, (rs, i) -> grupo(rs), grupoId).stream().findFirst();
    }

    /** Personas con asignación vigente hoy (o futura) en cada grupo del rol. */
    public java.util.Map<Long, Integer> personasPorGrupo(Long rolId, LocalDate hoy) {
        java.util.Map<Long, Integer> m = new java.util.HashMap<>();
        jdbc.query("""
                SELECT g.rol_grupo_id, count(DISTINCT et.empleado_id)
                FROM rol_grupo g
                JOIN empleado_turno et ON et.rol_grupo_id = g.rol_grupo_id
                JOIN empleado e ON e.empleado_id = et.empleado_id AND e.activo
                WHERE g.rol_rotativo_id = ? AND (et.vigente_hasta IS NULL OR et.vigente_hasta >= ?)
                GROUP BY g.rol_grupo_id
                """, rs -> {
            m.put(rs.getLong(1), rs.getInt(2));
        }, rolId, Date.valueOf(hoy));
        return m;
    }

    public Long crearRol(Long empresaId, String nombre, String tipo) {
        return jdbc.queryForObject("""
                INSERT INTO rol_rotativo (empresa_id, nombre, tipo) VALUES (?, ?, ?) RETURNING rol_rotativo_id
                """, Long.class, empresaId, nombre, tipo);
    }

    public void actualizarRol(Long rolId, String nombre, String tipo) {
        jdbc.update("UPDATE rol_rotativo SET nombre = ?, tipo = ? WHERE rol_rotativo_id = ?", nombre, tipo, rolId);
    }

    public void cambiarEstado(Long rolId, boolean activo) {
        jdbc.update("UPDATE rol_rotativo SET activo = ? WHERE rol_rotativo_id = ?", activo, rolId);
    }

    public void reemplazarPasos(Long empresaId, Long rolId, List<Long> turnos) {
        jdbc.update("DELETE FROM rol_paso WHERE rol_rotativo_id = ?", rolId);
        List<Object[]> filas = new ArrayList<>();
        for (int i = 0; i < turnos.size(); i++) {
            filas.add(new Object[]{empresaId, rolId, i, turnos.get(i)});
        }
        jdbc.batchUpdate("INSERT INTO rol_paso (empresa_id, rol_rotativo_id, posicion, turno_id) VALUES (?, ?, ?, ?)", filas);
    }

    public Long crearGrupo(Long empresaId, Long rolId, String nombre, LocalDate fechaInicio) {
        return jdbc.queryForObject("""
                INSERT INTO rol_grupo (empresa_id, rol_rotativo_id, nombre, fecha_inicio) VALUES (?, ?, ?, ?)
                RETURNING rol_grupo_id
                """, Long.class, empresaId, rolId, nombre, Date.valueOf(fechaInicio));
    }

    public void actualizarGrupo(Long grupoId, String nombre, LocalDate fechaInicio, boolean activo) {
        jdbc.update("UPDATE rol_grupo SET nombre = ?, fecha_inicio = ?, activo = ? WHERE rol_grupo_id = ?",
                nombre, Date.valueOf(fechaInicio), activo, grupoId);
    }

    private static Grupo grupo(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Grupo(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getDate(4).toLocalDate(), rs.getBoolean(5));
    }
}
