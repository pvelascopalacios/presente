package mx.com.checador.contador;

import lombok.RequiredArgsConstructor;
import mx.com.checador.tenant.TenantSession;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Usuario "sombra" del contador dentro de cada empresa: rol CONTADOR, contraseña inválida (no entra por el
 * login del panel). Con él, RLS, bitácora y correcciones funcionan igual que para cualquier usuario.
 * Ojo: deja fijada la empresa en la transacción.
 */
@Component
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class ContadorAccesos {

    private final JdbcTemplate jdbc;
    private final TenantSession tenantSession;

    /** Crea o reactiva el usuario del contador en la empresa y devuelve su id. */
    public long asegurarUsuario(long contadorId, String nombre, long empresaId) {
        tenantSession.fijar(empresaId);
        String mostrado = nombre + " (contador)";
        List<Long> ids = jdbc.queryForList("SELECT usuario_id FROM usuario WHERE contador_id = ?", Long.class, contadorId);
        if (!ids.isEmpty()) {
            jdbc.update("UPDATE usuario SET activo = true, nombre_mostrado = ? WHERE usuario_id = ?", mostrado, ids.get(0));
            return ids.get(0);
        }
        return jdbc.queryForObject("""
                INSERT INTO usuario (empresa_id, correo, password_hash, rol, contador_id, nombre_mostrado, debe_cambiar_password)
                VALUES (?, ?, '!', 'CONTADOR', ?, ?, false)
                RETURNING usuario_id
                """, Long.class, empresaId, "contador-" + contadorId + "-e" + empresaId + "@contador.invalid",
                contadorId, mostrado);
    }

    /** Desactiva el usuario del contador en la empresa y cierra sus sesiones abiertas. */
    public void desactivarUsuario(long contadorId, long empresaId) {
        tenantSession.fijar(empresaId);
        List<Long> ids = jdbc.queryForList("SELECT usuario_id FROM usuario WHERE contador_id = ?", Long.class, contadorId);
        for (Long id : ids) {
            jdbc.update("UPDATE usuario SET activo = false WHERE usuario_id = ?", id);
            jdbc.update("UPDATE refresh_token SET revocado_en = now() WHERE usuario_id = ? AND revocado_en IS NULL", id);
        }
    }

    public List<Long> empresas(long contadorId) {
        return jdbc.queryForList("SELECT empresa_id FROM contador_empresa WHERE contador_id = ? ORDER BY empresa_id",
                Long.class, contadorId);
    }
}
