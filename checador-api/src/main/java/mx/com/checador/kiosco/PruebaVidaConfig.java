package mx.com.checador.kiosco;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Cuándo pide la tablet el gesto de la prueba de vida: lo de la sucursal, o lo de la empresa si la sucursal no dice. */
@Component
@RequiredArgsConstructor
public class PruebaVidaConfig {

    public static final String APAGADA = "APAGADA";
    public static final String SOSPECHA = "SOSPECHA";
    public static final String SIEMPRE = "SIEMPRE";

    private final JdbcTemplate jdbc;

    /** Requiere la empresa ya fijada (se llama dentro de las peticiones del kiosco). */
    public String modo(Long sucursalId) {
        return jdbc.queryForList("""
                SELECT coalesce(s.prueba_vida, e.prueba_vida)
                FROM sucursal s JOIN empresa e ON e.empresa_id = s.empresa_id
                WHERE s.sucursal_id = ?
                """, String.class, sucursalId).stream().findFirst().orElse(SOSPECHA);
    }
}
