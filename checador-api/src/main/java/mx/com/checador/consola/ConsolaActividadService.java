package mx.com.checador.consola;

import lombok.RequiredArgsConstructor;
import mx.com.checador.consola.dto.ActividadConsolaDto;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Quién hizo qué en la consola. Inalterable; solo el Dueño lo consulta. */
@Service
@RequiredArgsConstructor
public class ConsolaActividadService {

    private final JdbcTemplate jdbc;

    /** En su propia transacción: si falla el registro, no tumba la acción que ya se hizo. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void registrar(Long adminId, String accion, Long empresaId, String detalle) {
        try {
            jdbc.update("INSERT INTO consola_actividad (admin_id, accion, empresa_id, detalle) VALUES (?, ?, ?, ?)",
                    adminId, accion, empresaId,
                    detalle == null ? null : detalle.substring(0, Math.min(detalle.length(), 500)));
        } catch (RuntimeException ignorada) {
            // La bitácora de cada empresa ya guarda el cambio; esto es solo la vista de la consola.
        }
    }

    @Transactional(readOnly = true)
    public List<ActividadConsolaDto> recientes(int limite) {
        return jdbc.query("""
                SELECT a.consola_actividad_id, a.creado_en, a.accion, a.detalle, a.empresa_id,
                       p.nombre AS admin, p.rol, e.nombre AS empresa
                FROM consola_actividad a
                JOIN plataforma_admin p ON p.admin_id = a.admin_id
                -- empresa tiene RLS: el nombre se lee con la función de la consola (SECURITY DEFINER)
                LEFT JOIN consola_empresas_nombres() e ON e.empresa_id = a.empresa_id
                ORDER BY a.creado_en DESC
                LIMIT ?
                """, (rs, i) -> new ActividadConsolaDto(rs.getLong("consola_actividad_id"),
                rs.getTimestamp("creado_en").toInstant(), rs.getString("admin"), rs.getString("rol"),
                rs.getString("accion"), (Long) rs.getObject("empresa_id", Long.class), rs.getString("empresa"),
                rs.getString("detalle")), limite);
    }
}
