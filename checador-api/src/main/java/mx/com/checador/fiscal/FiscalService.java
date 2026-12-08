package mx.com.checador.fiscal;

import lombok.RequiredArgsConstructor;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.fiscal.FiscalDtos.DatosFiscales;
import mx.com.checador.fiscal.FiscalDtos.RazonSocialDto;
import mx.com.checador.fiscal.FiscalDtos.RazonSocialRequest;
import mx.com.checador.fiscal.FiscalDtos.RegistroDto;
import mx.com.checador.fiscal.FiscalDtos.RegistroRequest;
import mx.com.checador.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Razones sociales (quién paga) y registros patronales del IMSS. La sucursal tiene un registro por defecto y el
 * empleado puede tener uno propio. También valida NSS, CURP y RFC del empleado. Nada es obligatorio.
 */
@Service
@Transactional
@RequiredArgsConstructor
public class FiscalService {

    private final JdbcTemplate jdbc;
    private final BitacoraService bitacora;

    // ------------------------------------------------------------------ catálogo

    public List<RazonSocialDto> listar() {
        asegurarPrincipal();
        Map<Long, List<RegistroDto>> registros = new HashMap<>();
        jdbc.query("""
                SELECT rp.registro_patronal_id, rp.razon_social_id, rp.clave, rp.descripcion, rp.activo,
                       COALESCE((SELECT array_agg(s.nombre ORDER BY s.nombre) FROM sucursal s
                                 WHERE s.registro_patronal_id = rp.registro_patronal_id), '{}') AS sucursales,
                       (SELECT count(*) FROM v_empleado_fiscal f JOIN empleado e ON e.empleado_id = f.empleado_id AND e.activo
                         WHERE f.registro_patronal_id = rp.registro_patronal_id) AS personas
                FROM registro_patronal rp
                ORDER BY rp.activo DESC, rp.clave
                """, (ResultSet rs) -> {
            RegistroDto r = new RegistroDto(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getBoolean(5),
                    textos(rs.getArray(6)), rs.getInt(7));
            registros.computeIfAbsent(r.razonSocialId(), k -> new ArrayList<>()).add(r);
        });
        return jdbc.query("""
                SELECT rs.razon_social_id, rs.nombre, rs.rfc, rs.principal, rs.activo,
                       (SELECT count(*) FROM v_empleado_fiscal f JOIN empleado e ON e.empleado_id = f.empleado_id AND e.activo
                         WHERE f.razon_social_id = rs.razon_social_id) AS personas
                FROM razon_social rs
                ORDER BY rs.principal DESC, rs.activo DESC, lower(rs.nombre)
                """, (rs, i) -> new RazonSocialDto(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getBoolean(4),
                rs.getBoolean(5), rs.getInt(6), registros.getOrDefault(rs.getLong(1), List.of())));
    }

    public RazonSocialDto crearRazonSocial(RazonSocialRequest req) {
        asegurarPrincipal();
        String rfc = rfcPatron(req.rfc());
        Long id = jdbc.queryForObject("""
                INSERT INTO razon_social (empresa_id, nombre, rfc) VALUES (?, ?, ?) RETURNING razon_social_id
                """, Long.class, TenantContext.require(), req.nombre().trim(), rfc);
        bitacora.registrar("ALTA", "razon_social", id, null, Map.of("nombre", req.nombre().trim(), "rfc", String.valueOf(rfc)));
        return razonSocial(id);
    }

    public RazonSocialDto actualizarRazonSocial(Long id, RazonSocialRequest req) {
        RazonSocialDto antes = razonSocial(id);
        String rfc = rfcPatron(req.rfc());
        jdbc.update("UPDATE razon_social SET nombre = ?, rfc = ? WHERE razon_social_id = ?", req.nombre().trim(), rfc, id);
        // La principal es la de la empresa: se mantienen iguales.
        if (antes.principal()) {
            jdbc.update("UPDATE empresa SET razon_social = ?, rfc = ? WHERE empresa_id = ?",
                    req.nombre().trim(), rfc, TenantContext.require());
        }
        RazonSocialDto dto = razonSocial(id);
        bitacora.registrar("CAMBIO", "razon_social", id, Map.of("nombre", antes.nombre(), "rfc", String.valueOf(antes.rfc())),
                Map.of("nombre", dto.nombre(), "rfc", String.valueOf(dto.rfc())));
        return dto;
    }

    public RazonSocialDto estadoRazonSocial(Long id, boolean activo) {
        RazonSocialDto r = razonSocial(id);
        if (!activo) {
            if (r.principal()) {
                throw BusinessException.unprocessable("La razón social principal no se puede desactivar.");
            }
            if (r.registros().stream().anyMatch(RegistroDto::activo)) {
                throw BusinessException.unprocessable("Primero desactiva sus registros patronales.");
            }
        }
        jdbc.update("UPDATE razon_social SET activo = ? WHERE razon_social_id = ?", activo, id);
        bitacora.registrar(activo ? "REACTIVACION" : "BAJA", "razon_social", id, null, Map.of("nombre", r.nombre()));
        return razonSocial(id);
    }

    public RegistroDto crearRegistro(RegistroRequest req) {
        RazonSocialDto rs = razonSocial(req.razonSocialId());
        if (!rs.activo()) {
            throw BusinessException.unprocessable("Esa razón social está inactiva.");
        }
        String clave = req.clave().trim().toUpperCase(Locale.ROOT);
        validarClaveLibre(clave, null);
        Long id = jdbc.queryForObject("""
                INSERT INTO registro_patronal (empresa_id, razon_social_id, clave, descripcion) VALUES (?, ?, ?, ?)
                RETURNING registro_patronal_id
                """, Long.class, TenantContext.require(), rs.razonSocialId(), clave, blanco(req.descripcion()));
        bitacora.registrar("ALTA", "registro_patronal", id, null, Map.of("clave", clave, "razonSocial", rs.nombre()));
        return registro(id);
    }

    public RegistroDto actualizarRegistro(Long id, RegistroRequest req) {
        RegistroDto antes = registro(id);
        razonSocial(req.razonSocialId());
        String clave = req.clave().trim().toUpperCase(Locale.ROOT);
        validarClaveLibre(clave, id);
        jdbc.update("UPDATE registro_patronal SET razon_social_id = ?, clave = ?, descripcion = ? WHERE registro_patronal_id = ?",
                req.razonSocialId(), clave, blanco(req.descripcion()), id);
        RegistroDto dto = registro(id);
        bitacora.registrar("CAMBIO", "registro_patronal", id, Map.of("clave", antes.clave()), Map.of("clave", dto.clave()));
        return dto;
    }

    public RegistroDto estadoRegistro(Long id, boolean activo) {
        RegistroDto r = registro(id);
        if (!activo && (r.personas() > 0 || !r.sucursales().isEmpty())) {
            throw BusinessException.unprocessable("Este registro lo usan " + r.personas() + " personas o alguna sucursal. "
                    + "Cámbialas a otro registro primero.");
        }
        jdbc.update("UPDATE registro_patronal SET activo = ? WHERE registro_patronal_id = ?", activo, id);
        bitacora.registrar(activo ? "REACTIVACION" : "BAJA", "registro_patronal", id, null, Map.of("clave", r.clave()));
        return registro(id);
    }

    // ------------------------------------------------------------------ uso desde otros módulos

    /** Valida que el registro exista y esté activo (null = ninguno). */
    public void validarRegistro(Long registroPatronalId) {
        if (registroPatronalId == null) {
            return;
        }
        Boolean activo = jdbc.query("SELECT activo FROM registro_patronal WHERE registro_patronal_id = ?",
                rs -> rs.next() ? rs.getBoolean(1) : null, registroPatronalId);
        if (activo == null) {
            throw BusinessException.badRequest("El registro patronal no existe.");
        }
        if (!activo) {
            throw BusinessException.unprocessable("Ese registro patronal está inactivo.");
        }
    }

    /** Busca un registro por su clave (carga masiva). */
    public Optional<Long> registroPorClave(String clave) {
        if (clave == null || clave.isBlank()) {
            return Optional.empty();
        }
        return jdbc.queryForList("SELECT registro_patronal_id FROM registro_patronal WHERE clave = ? AND activo",
                Long.class, clave.trim().toUpperCase(Locale.ROOT)).stream().findFirst();
    }

    @Transactional(readOnly = true)
    public DatosFiscales de(Long empleadoId) {
        return todos().getOrDefault(empleadoId, DatosFiscales.VACIO);
    }

    /** Datos fiscales de todos los empleados (para reportes). */
    @Transactional(readOnly = true)
    public Map<Long, DatosFiscales> todos() {
        Map<Long, DatosFiscales> m = new HashMap<>();
        jdbc.query("""
                SELECT empleado_id, registro_patronal_id, registro_patronal, razon_social_id, razon_social, rfc_patron,
                       nss, curp, rfc, registro_propio
                FROM v_empleado_fiscal
                """, (ResultSet rs) -> {
            m.put(rs.getLong(1), new DatosFiscales(rs.getObject(2, Long.class), rs.getString(3), rs.getObject(4, Long.class),
                    rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9), rs.getBoolean(10)));
        });
        return m;
    }

    /**
     * Empleados de una razón social y/o de un registro patronal (para filtrar reportes). Vacío = sin filtro.
     */
    @Transactional(readOnly = true)
    public Optional<Set<Long>> filtro(Long razonSocialId, Long registroPatronalId) {
        if (razonSocialId == null && registroPatronalId == null) {
            return Optional.empty();
        }
        Set<Long> ids = new HashSet<>();
        todos().forEach((id, f) -> {
            boolean ok = (razonSocialId == null || razonSocialId.equals(f.razonSocialId()))
                    && (registroPatronalId == null || registroPatronalId.equals(f.registroPatronalId()));
            if (ok) {
                ids.add(id);
            }
        });
        return Optional.of(ids);
    }

    /** Registros patronales a los que se aplica un reporte "uno por registro". */
    public List<RegistroDto> registrosDe(Long razonSocialId, Long registroPatronalId) {
        List<RegistroDto> out = new ArrayList<>();
        for (RazonSocialDto rs : listar()) {
            if (razonSocialId != null && !razonSocialId.equals(rs.razonSocialId())) {
                continue;
            }
            for (RegistroDto r : rs.registros()) {
                if (registroPatronalId == null || registroPatronalId.equals(r.registroPatronalId())) {
                    out.add(r);
                }
            }
        }
        return out;
    }

    /** Texto para el encabezado de un reporte filtrado: "Servicios Espiga S.C. · RFC … · Registro patronal …". */
    @Transactional(readOnly = true)
    public Optional<String> encabezado(Long razonSocialId, Long registroPatronalId) {
        if (razonSocialId == null && registroPatronalId == null) {
            return Optional.empty();
        }
        Map<String, Object> row = jdbc.queryForList("""
                SELECT rs.nombre, rs.rfc, rp.clave
                FROM razon_social rs
                LEFT JOIN registro_patronal rp ON rp.razon_social_id = rs.razon_social_id AND rp.registro_patronal_id = ?
                WHERE rs.razon_social_id = coalesce(?, (SELECT razon_social_id FROM registro_patronal WHERE registro_patronal_id = ?))
                """, registroPatronalId, razonSocialId, registroPatronalId).stream().findFirst().orElse(null);
        if (row == null) {
            return Optional.empty();
        }
        StringBuilder sb = new StringBuilder(String.valueOf(row.get("nombre")));
        if (row.get("rfc") != null) {
            sb.append(" · RFC ").append(row.get("rfc"));
        }
        if (row.get("clave") != null) {
            sb.append(" · Registro patronal ").append(row.get("clave"));
        }
        return Optional.of(sb.toString());
    }

    // ------------------------------------------------------------------ NSS, CURP y RFC del empleado

    /** NSS: 11 dígitos con dígito verificador (algoritmo de Luhn sobre los 10 primeros). */
    public static String nss(String v) {
        String s = blanco(v);
        if (s == null) {
            return null;
        }
        s = s.replaceAll("[\\s-]", "");
        if (!s.matches("^[0-9]{11}$")) {
            throw BusinessException.badRequest("El NSS son 11 números.");
        }
        int suma = 0;
        for (int i = 0; i < 10; i++) {
            int d = (s.charAt(i) - '0') * (i % 2 == 1 ? 2 : 1);
            suma += d > 9 ? d - 9 : d;
        }
        if ((10 - suma % 10) % 10 != s.charAt(10) - '0') {
            throw BusinessException.badRequest("El NSS no es válido: revisa que esté bien escrito.");
        }
        return s;
    }

    public static String curp(String v) {
        String s = blanco(v);
        if (s == null) {
            return null;
        }
        s = s.toUpperCase(Locale.ROOT);
        if (!s.matches("^[A-Z][AEIOUX][A-Z]{2}[0-9]{6}[HMX][A-Z]{5}[A-Z0-9][0-9]$")) {
            throw BusinessException.badRequest("La CURP no es válida (18 caracteres).");
        }
        return s;
    }

    /** RFC de persona física: 13 caracteres. */
    public static String rfcPersona(String v) {
        String s = blanco(v);
        if (s == null) {
            return null;
        }
        s = s.toUpperCase(Locale.ROOT);
        if (!s.matches("^[A-ZÑ&]{4}[0-9]{6}[A-Z0-9]{3}$")) {
            throw BusinessException.badRequest("El RFC del empleado no es válido (13 caracteres).");
        }
        return s;
    }

    // ------------------------------------------------------------------

    /** Una empresa nueva (dada de alta después de V22) recibe su razón social principal la primera vez. */
    private void asegurarPrincipal() {
        jdbc.update("""
                INSERT INTO razon_social (empresa_id, nombre, rfc, principal)
                SELECT empresa_id, razon_social, rfc, true FROM empresa e
                WHERE e.empresa_id = ? AND NOT EXISTS (SELECT 1 FROM razon_social r WHERE r.empresa_id = e.empresa_id AND r.principal)
                """, TenantContext.require());
    }

    private RazonSocialDto razonSocial(Long id) {
        return listar().stream().filter(r -> r.razonSocialId().equals(id)).findFirst()
                .orElseThrow(() -> BusinessException.notFound("La razón social no existe."));
    }

    private RegistroDto registro(Long id) {
        return listar().stream().flatMap(r -> r.registros().stream()).filter(r -> r.registroPatronalId().equals(id))
                .findFirst().orElseThrow(() -> BusinessException.notFound("El registro patronal no existe."));
    }

    private void validarClaveLibre(String clave, Long id) {
        List<Long> ids = jdbc.queryForList("SELECT registro_patronal_id FROM registro_patronal WHERE clave = ?", Long.class, clave);
        if (ids.stream().anyMatch(x -> !x.equals(id))) {
            throw BusinessException.conflict("Ese registro patronal ya está dado de alta.");
        }
    }

    private static String rfcPatron(String v) {
        String s = blanco(v);
        return s == null ? null : s.toUpperCase(Locale.ROOT);
    }

    private static String blanco(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static List<String> textos(Array a) throws SQLException {
        return a == null ? List.of() : Arrays.asList((String[]) a.getArray());
    }
}
