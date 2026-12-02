package mx.com.checador.setup;

import lombok.RequiredArgsConstructor;
import mx.com.checador.common.BusinessException;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Map;

/** Primer arranque: crea empresa, matriz y primer ADMIN_RH (función setup_inicial en V2). */
@Service
@RequiredArgsConstructor
public class SetupService {

    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;

    @Transactional(readOnly = true)
    public boolean requerido() {
        return !Boolean.TRUE.equals(jdbcTemplate.queryForObject("SELECT setup_hay_empresas()", Boolean.class));
    }

    @Transactional
    public Map<String, Object> ejecutar(SetupRequest req) {
        if (!requerido()) {
            throw BusinessException.conflict("El sistema ya fue configurado.");
        }
        String zona = req.zonaHoraria() == null || req.zonaHoraria().isBlank() ? "America/Mexico_City" : req.zonaHoraria();
        try {
            ZoneId.of(zona);
        } catch (DateTimeException e) {
            throw BusinessException.badRequest("La zona horaria no es válida.");
        }
        try {
            return jdbcTemplate.queryForMap(
                    "SELECT o_empresa_id AS \"empresaId\", o_sucursal_id AS \"sucursalId\", o_usuario_id AS \"usuarioId\" "
                            + "FROM setup_inicial(?, ?, ?, ?, ?, ?, ?, ?)",
                    req.clave(), req.razonSocial().trim(), vacioANull(req.nombreComercial()), vacioANull(req.rfc()),
                    zona, req.sucursal().trim(), req.correoAdmin().trim().toLowerCase(),
                    passwordEncoder.encode(req.passwordAdmin()));
        } catch (DataAccessException e) {
            if (String.valueOf(e.getMessage()).contains("SETUP_YA_REALIZADO")) {
                throw BusinessException.conflict("El sistema ya fue configurado.");
            }
            throw e;
        }
    }

    private static String vacioANull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
