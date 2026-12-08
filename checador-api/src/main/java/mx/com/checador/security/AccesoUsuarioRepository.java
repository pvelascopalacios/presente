package mx.com.checador.security;

import lombok.RequiredArgsConstructor;
import mx.com.checador.domain.seguridad.Permiso;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Array;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Lee y guarda permisos y alcance (columnas de usuario agregadas en V20). Requiere la empresa ya fijada. */
@Component
@RequiredArgsConstructor
public class AccesoUsuarioRepository {

    private final JdbcTemplate jdbc;

    public Optional<AccesoUsuario> buscar(Long usuarioId) {
        return jdbc.query("""
                SELECT plantilla, permisos, alcance, sucursales, empleado_id FROM usuario WHERE usuario_id = ?
                """, (rs, i) -> new AccesoUsuario(
                rs.getString("plantilla"),
                permisos(rs.getArray("permisos")),
                rs.getString("alcance"),
                ids(rs.getArray("sucursales")),
                rs.getObject("empleado_id", Long.class)), usuarioId).stream().findFirst();
    }

    public void guardar(Long usuarioId, String plantilla, Set<Permiso> permisos, String alcance, List<Long> sucursales) {
        jdbc.update("""
                UPDATE usuario SET plantilla = ?, permisos = ?::text[], alcance = ?, sucursales = ?::bigint[]
                WHERE usuario_id = ?
                """, plantilla, arreglo(permisos.stream().map(Enum::name).sorted().toList()), alcance,
                arreglo(sucursales.stream().map(String::valueOf).toList()), usuarioId);
    }

    /** Literal de arreglo de PostgreSQL: {A,B,C}. Los valores son nombres de enum o números: sin comillas ni comas. */
    private static String arreglo(List<String> valores) {
        return "{" + String.join(",", valores) + "}";
    }

    static Set<Permiso> permisos(Array a) throws SQLException {
        EnumSet<Permiso> out = EnumSet.noneOf(Permiso.class);
        if (a == null) {
            return out;
        }
        for (String s : (String[]) a.getArray()) {
            try {
                out.add(Permiso.valueOf(s));
            } catch (IllegalArgumentException ignorado) {
                // Un permiso que ya no existe se ignora.
            }
        }
        return out;
    }

    static List<Long> ids(Array a) throws SQLException {
        if (a == null) {
            return List.of();
        }
        Object[] v = (Object[]) a.getArray();
        return Arrays.stream(v).map(x -> ((Number) x).longValue()).toList();
    }
}
