package mx.com.checador.consola;

import lombok.RequiredArgsConstructor;
import mx.com.checador.common.BusinessException;
import mx.com.checador.consola.dto.AccesoMiembroDto;
import mx.com.checador.consola.dto.MiembroConsolaDto;
import mx.com.checador.consola.dto.MiembroRequest;
import mx.com.checador.usuario.UsuarioPanelService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

/**
 * Usuarios de la consola (pantalla Equipo). Solo el Dueño entra aquí.
 * Reglas: nadie se desactiva ni se quita el rol de Dueño a sí mismo, y siempre queda al menos un Dueño activo.
 */
@Service
@RequiredArgsConstructor
public class ConsolaEquipoService {

    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final ConsolaProperties props;

    @Transactional(readOnly = true)
    public List<MiembroConsolaDto> listar() {
        return jdbc.query("""
                SELECT admin_id, nombre, correo, rol, activo, bloqueado_hasta, debe_cambiar_password, ultimo_acceso, creado_en
                FROM plataforma_admin
                ORDER BY activo DESC, CASE rol WHEN 'DUENO' THEN 0 ELSE 1 END, lower(nombre)
                """, (rs, i) -> {
            Timestamp bloqueo = rs.getTimestamp("bloqueado_hasta");
            Timestamp ultimo = rs.getTimestamp("ultimo_acceso");
            return new MiembroConsolaDto(rs.getLong("admin_id"), rs.getString("nombre"), rs.getString("correo"),
                    rs.getString("rol"), rs.getBoolean("activo"),
                    bloqueo != null && bloqueo.toInstant().isAfter(Instant.now()),
                    rs.getBoolean("debe_cambiar_password"),
                    ultimo == null ? null : ultimo.toInstant(), rs.getTimestamp("creado_en").toInstant());
        });
    }

    @Transactional
    public AccesoMiembroDto crear(MiembroRequest req, Long porAdmin) {
        String temporal = UsuarioPanelService.contrasenaTemporal();
        Long id;
        try {
            id = jdbc.queryForObject("""
                    INSERT INTO plataforma_admin (correo, nombre, password_hash, rol, debe_cambiar_password, creado_por)
                    VALUES (lower(?), ?, ?, ?, true, ?) RETURNING admin_id
                    """, Long.class, req.correo().trim(), req.nombre().trim(), passwordEncoder.encode(temporal),
                    req.rol(), porAdmin);
        } catch (DuplicateKeyException e) {
            throw BusinessException.conflict("Ya hay un usuario de la consola con ese correo.");
        }
        return new AccesoMiembroDto(req.correo().trim().toLowerCase(), temporal, direccion(), uno(id));
    }

    @Transactional
    public MiembroConsolaDto actualizar(Long id, MiembroRequest req, Long porAdmin) {
        MiembroConsolaDto antes = uno(id);
        boolean activo = req.activo() == null || req.activo();
        if (id.equals(porAdmin) && !activo) {
            throw BusinessException.unprocessable("No puedes desactivar tu propia cuenta.");
        }
        if (id.equals(porAdmin) && !"DUENO".equals(req.rol())) {
            throw BusinessException.unprocessable("No puedes quitarte el rol de Dueño a ti mismo; pídeselo a otro Dueño.");
        }
        boolean dejaDeSerDuenoActivo = "DUENO".equals(antes.rol()) && antes.activo()
                && (!"DUENO".equals(req.rol()) || !activo);
        if (dejaDeSerDuenoActivo && duenosActivos() <= 1) {
            throw BusinessException.unprocessable("Debe quedar al menos un Dueño activo en la consola.");
        }
        try {
            jdbc.update("UPDATE plataforma_admin SET nombre = ?, correo = lower(?), rol = ?, activo = ? WHERE admin_id = ?",
                    req.nombre().trim(), req.correo().trim(), req.rol(), activo, id);
        } catch (DuplicateKeyException e) {
            throw BusinessException.conflict("Ya hay un usuario de la consola con ese correo.");
        }
        return uno(id);
    }

    /** Contraseña temporal nueva; también lo desbloquea. */
    @Transactional
    public AccesoMiembroDto restablecer(Long id) {
        MiembroConsolaDto m = uno(id);
        if (!m.activo()) {
            throw BusinessException.unprocessable("La cuenta está desactivada. Actívala primero.");
        }
        String temporal = UsuarioPanelService.contrasenaTemporal();
        jdbc.update("""
                UPDATE plataforma_admin
                SET password_hash = ?, debe_cambiar_password = true, intentos_fallidos = 0, bloqueado_hasta = NULL
                WHERE admin_id = ?""", passwordEncoder.encode(temporal), id);
        return new AccesoMiembroDto(m.correo(), temporal, direccion(), uno(id));
    }

    public MiembroConsolaDto uno(Long id) {
        return listar().stream().filter(m -> m.adminId().equals(id)).findFirst()
                .orElseThrow(() -> BusinessException.notFound("El usuario de la consola no existe."));
    }

    private int duenosActivos() {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM plataforma_admin WHERE activo AND rol = 'DUENO'", Integer.class);
        return n == null ? 0 : n;
    }

    private String direccion() {
        return "https://consola." + props.dominioBase();
    }
}
