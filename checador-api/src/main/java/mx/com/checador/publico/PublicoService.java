package mx.com.checador.publico;

import lombok.RequiredArgsConstructor;
import mx.com.checador.common.BusinessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Datos que se pueden ver sin sesión (función SECURITY DEFINER publico_empresa_por_clave). */
@Service
@RequiredArgsConstructor
public class PublicoService {

    private final JdbcTemplate jdbc;

    /** Aviso de privacidad vigente de una empresa (texto publicado; sin sesión). */
    @Transactional(readOnly = true)
    public AvisoPublicoDto aviso(String clave) {
        if (clave == null || !clave.matches("^[a-z0-9][a-z0-9-]{1,39}$")) {
            throw BusinessException.notFound("No encontramos esta dirección.");
        }
        return jdbc.query("SELECT empresa, version, texto, publicado_en FROM publico_aviso_privacidad(?)",
                        (rs, i) -> new AvisoPublicoDto(rs.getString(1), rs.getInt(2), rs.getString(3),
                                rs.getTimestamp(4).toInstant()), clave)
                .stream().findFirst()
                .orElseThrow(() -> BusinessException.notFound("Esta empresa todavía no publica su aviso de privacidad."));
    }

    @Transactional(readOnly = true)
    public EmpresaPublicaDto empresa(String clave) {
        if (clave == null || !clave.matches("^[a-z0-9][a-z0-9-]{1,39}$")) {
            throw BusinessException.notFound("No encontramos esta dirección.");
        }
        return jdbc.query("SELECT clave, nombre, activo, pausa_por_pago FROM publico_empresa_por_clave(?)",
                        (rs, i) -> new EmpresaPublicaDto(rs.getString("clave"), rs.getString("nombre"), rs.getBoolean("activo"),
                                rs.getBoolean("pausa_por_pago")),
                        clave)
                .stream().findFirst()
                .orElseThrow(() -> BusinessException.notFound("No encontramos esta dirección."));
    }
}
