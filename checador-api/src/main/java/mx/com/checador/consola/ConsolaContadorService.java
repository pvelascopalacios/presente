package mx.com.checador.consola;

import lombok.RequiredArgsConstructor;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.consola.dto.AccesoContadorDto;
import mx.com.checador.consola.dto.ContadorConsolaDto;
import mx.com.checador.consola.dto.ContadorRequest;
import mx.com.checador.consola.dto.EmpresaNombreDto;
import mx.com.checador.contador.ContadorAccesos;
import mx.com.checador.usuario.UsuarioPanelService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/** Contadores externos desde la consola: alta, empresas asignadas, desactivar y restablecer contraseña. */
@Service
@RequiredArgsConstructor
public class ConsolaContadorService {

    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final ContadorAccesos accesos;
    private final BitacoraService bitacora;
    private final ConsolaProperties props;

    @Transactional(readOnly = true)
    public List<EmpresaNombreDto> empresas() {
        return jdbc.query("SELECT * FROM consola_empresas_nombres()",
                (rs, i) -> new EmpresaNombreDto(rs.getLong("empresa_id"), rs.getString("nombre"), rs.getBoolean("activo")));
    }

    @Transactional(readOnly = true)
    public List<ContadorConsolaDto> listar() {
        Map<Long, EmpresaNombreDto> nombres = empresas().stream()
                .collect(Collectors.toMap(EmpresaNombreDto::empresaId, e -> e));
        Map<Long, List<EmpresaNombreDto>> asignadas = new HashMap<>();
        jdbc.query("SELECT contador_id, empresa_id FROM contador_empresa", (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
            EmpresaNombreDto e = nombres.get(rs.getLong("empresa_id"));
            if (e != null) {
                asignadas.computeIfAbsent(rs.getLong("contador_id"), k -> new ArrayList<>()).add(e);
            }
        });
        Instant ahora = Instant.now();
        return jdbc.query("""
                SELECT contador_id, nombre, correo, activo, debe_cambiar_password, bloqueado_hasta, ultimo_acceso, creado_en
                FROM contador ORDER BY activo DESC, lower(nombre)
                """, (rs, i) -> {
            long id = rs.getLong("contador_id");
            Timestamp bloqueo = rs.getTimestamp("bloqueado_hasta");
            Timestamp ultimo = rs.getTimestamp("ultimo_acceso");
            List<EmpresaNombreDto> lista = new ArrayList<>(asignadas.getOrDefault(id, List.of()));
            lista.sort(Comparator.comparing(e -> e.nombre().toLowerCase()));
            return new ContadorConsolaDto(id, rs.getString("nombre"), rs.getString("correo"), rs.getBoolean("activo"),
                    rs.getBoolean("debe_cambiar_password"), bloqueo != null && bloqueo.toInstant().isAfter(ahora),
                    ultimo == null ? null : ultimo.toInstant(), rs.getTimestamp("creado_en").toInstant(), lista);
        });
    }

    @Transactional
    public AccesoContadorDto crear(ContadorRequest req, Long adminId) {
        String temporal = UsuarioPanelService.contrasenaTemporal();
        long id;
        try {
            id = jdbc.queryForObject("""
                    INSERT INTO contador (nombre, correo, password_hash) VALUES (?, lower(?), ?) RETURNING contador_id
                    """, Long.class, req.nombre().trim(), req.correo().trim(), passwordEncoder.encode(temporal));
        } catch (DuplicateKeyException e) {
            throw BusinessException.conflict("Ya hay un contador con ese correo.");
        }
        asignar(id, req.nombre().trim(), new LinkedHashSet<>(req.empresaIds()), Set.of(), adminId);
        return new AccesoContadorDto(req.correo().trim().toLowerCase(), temporal, direccion(), uno(id));
    }

    @Transactional
    public ContadorConsolaDto actualizar(Long id, ContadorRequest req, Long adminId) {
        ContadorConsolaDto actual = uno(id);
        boolean activo = req.activo() == null ? actual.activo() : req.activo();
        try {
            jdbc.update("UPDATE contador SET nombre = ?, correo = lower(?), activo = ? WHERE contador_id = ?",
                    req.nombre().trim(), req.correo().trim(), activo, id);
        } catch (DuplicateKeyException e) {
            throw BusinessException.conflict("Ya hay un contador con ese correo.");
        }
        Set<Long> antes = new HashSet<>(accesos.empresas(id));
        Set<Long> despues = new LinkedHashSet<>(req.empresaIds());
        if (activo) {
            // Al reactivar se vuelven a habilitar sus usuarios en las empresas que conserva.
            Set<Long> rehabilitar = new HashSet<>();
            if (!actual.activo()) {
                rehabilitar.addAll(despues);
                rehabilitar.retainAll(antes);
            }
            asignar(id, req.nombre().trim(), despues, antes, adminId);
            for (Long empresaId : rehabilitar) {
                accesos.asegurarUsuario(id, req.nombre().trim(), empresaId);
            }
        } else {
            // Desactivado: conserva sus asignaciones, pero sin usuarios activos ni sesiones abiertas.
            asignar(id, req.nombre().trim(), despues, antes, adminId);
            for (Long empresaId : despues) {
                accesos.desactivarUsuario(id, empresaId);
            }
        }
        return uno(id);
    }

    /** Contraseña temporal nueva; también lo desbloquea. */
    @Transactional
    public AccesoContadorDto restablecer(Long id, Long adminId) {
        ContadorConsolaDto c = uno(id);
        String temporal = UsuarioPanelService.contrasenaTemporal();
        jdbc.update("""
                UPDATE contador SET password_hash = ?, debe_cambiar_password = true, intentos_fallidos = 0, bloqueado_hasta = NULL
                WHERE contador_id = ?""", passwordEncoder.encode(temporal), id);
        return new AccesoContadorDto(c.correo(), temporal, direccion(), uno(id));
    }

    // -----------------------------------------------------------------

    private void asignar(long contadorId, String nombre, Set<Long> despues, Set<Long> antes, Long adminId) {
        Set<Long> validas = empresas().stream().map(EmpresaNombreDto::empresaId).collect(Collectors.toSet());
        if (!validas.containsAll(despues)) {
            throw BusinessException.badRequest("Alguna de las empresas elegidas no existe.");
        }
        for (Long empresaId : despues) {
            if (!antes.contains(empresaId)) {
                jdbc.update("INSERT INTO contador_empresa (contador_id, empresa_id) VALUES (?, ?)", contadorId, empresaId);
                accesos.asegurarUsuario(contadorId, nombre, empresaId);
                bitacora.registrar(null, "CONTADOR_ASIGNADO", "contador", contadorId, null,
                        Map.of("adminConsola", adminId, "contador", nombre));
            }
        }
        for (Long empresaId : antes) {
            if (!despues.contains(empresaId)) {
                jdbc.update("DELETE FROM contador_empresa WHERE contador_id = ? AND empresa_id = ?", contadorId, empresaId);
                accesos.desactivarUsuario(contadorId, empresaId);
                bitacora.registrar(null, "CONTADOR_RETIRADO", "contador", contadorId, null,
                        Map.of("adminConsola", adminId, "contador", nombre));
            }
        }
    }

    private ContadorConsolaDto uno(Long id) {
        return listar().stream().filter(c -> c.contadorId().equals(id)).findFirst()
                .orElseThrow(() -> BusinessException.notFound("El contador no existe."));
    }

    private String direccion() {
        return "https://contadores." + props.dominioBase();
    }
}
