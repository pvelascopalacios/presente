package mx.com.checador.gafete;

import lombok.RequiredArgsConstructor;
import mx.com.checador.biometria.BiometriaCrypto;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.gafete.GafeteDtos.*;
import mx.com.checador.security.AlcanceService;
import mx.com.checador.security.CurrentUserService;
import mx.com.checador.storage.FotoStorage;
import mx.com.checador.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Gafete con QR. El QR lleva "PRS1." + un código secreto al azar (no el número de empleado), así que no se
 * puede fabricar uno con el número de otro. Se guarda la huella SHA-256 para identificarlo (también la usa
 * la tablet sin red) y el código cifrado para reimprimir la misma credencial. Reponer anula el anterior.
 */
@Service
@Transactional
@RequiredArgsConstructor
public class GafeteService {

    public static final String PREFIJO = "PRS1.";
    private static final int BYTES_CODIGO = 24;
    private static final int FOTO_MAX = 2 * 1024 * 1024;

    private final JdbcTemplate jdbc;
    private final BiometriaCrypto crypto;
    private final AlcanceService alcance;
    private final CurrentUserService currentUser;
    private final BitacoraService bitacora;
    private final FotoStorage fotos;
    private final SecureRandom random = new SecureRandom();

    /** Gafete vigente: versión, código (para el QR) y desde cuándo. */
    public record Vigente(int version, String codigo, Instant desde) {
        public String contenidoQr() {
            return PREFIJO + codigo;
        }
    }

    /** Lo que se sabe de un QR leído: de quién es y si sigue vigente. */
    public record Leido(long empleadoId, int version, boolean vigente, boolean empleadoActivo) {
    }

    /** Para la tablet: la huella de cada gafete vigente de su sucursal (para identificarlo sin red). */
    public record ParaKiosco(Long empleadoId, String numeroEmpleado, String nombre, String huella, int version) {
    }

    // ------------------------------------------------------------ configuración

    @Transactional(readOnly = true)
    public boolean activo() {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT gafete_activo FROM empresa WHERE empresa_id = ?",
                Boolean.class, TenantContext.require()));
    }

    public ConfiguracionDto guardar(boolean activo) {
        boolean antes = activo();
        if (antes != activo) {
            jdbc.update("UPDATE empresa SET gafete_activo = ? WHERE empresa_id = ?", activo, TenantContext.require());
            bitacora.registrar("GAFETE_CONFIG", "empresa", TenantContext.require(), Map.of("activo", antes),
                    Map.of("activo", activo));
        }
        return new ConfiguracionDto(activo);
    }

    // ------------------------------------------------------------ gafete

    /** El vigente; si no hay, lo crea (versión 1, o la siguiente si hubo anteriores). */
    public Vigente asegurar(Long empleadoId) {
        return vigente(empleadoId).orElseGet(() -> crear(empleadoId));
    }

    /** Anula el gafete vigente y crea uno nuevo: el anterior deja de checar al momento. */
    public Vigente reponer(Long empleadoId) {
        alcance.exigir(empleadoId);
        activoOError(empleadoId);
        int anulados = jdbc.update("""
                UPDATE empleado_gafete SET revocado_en = now()
                WHERE empleado_id = ? AND revocado_en IS NULL
                """, empleadoId);
        Vigente v = crear(empleadoId);
        bitacora.registrar("GAFETE_REPUESTO", "empleado", empleadoId, Map.of("anulados", anulados),
                Map.of("version", v.version()));
        return v;
    }

    @Transactional(readOnly = true)
    public Optional<Vigente> vigente(Long empleadoId) {
        Long empresa = TenantContext.require();
        return jdbc.query("""
                SELECT version, token_cifrado, creado_en FROM empleado_gafete
                WHERE empleado_id = ? AND revocado_en IS NULL
                """, (rs, i) -> {
            int version = rs.getInt("version");
            String codigo = new String(crypto.descifrar(rs.getBytes("token_cifrado"), asociado(empresa, empleadoId, version)),
                    StandardCharsets.UTF_8);
            return new Vigente(version, codigo, rs.getTimestamp("creado_en").toInstant());
        }, empleadoId).stream().findFirst();
    }

    private Vigente crear(Long empleadoId) {
        Long empresa = TenantContext.require();
        Integer max = jdbc.queryForObject("SELECT max(version) FROM empleado_gafete WHERE empleado_id = ?",
                Integer.class, empleadoId);
        int version = max == null ? 1 : max + 1;
        byte[] crudo = new byte[BYTES_CODIGO];
        random.nextBytes(crudo);
        String codigo = Base64.getUrlEncoder().withoutPadding().encodeToString(crudo);
        Long usuario = currentUser.usuarioIdOpcional().orElse(null);
        jdbc.update("""
                INSERT INTO empleado_gafete (empresa_id, empleado_id, version, token_hash, token_cifrado, creado_por)
                VALUES (?, ?, ?, ?, ?, ?)
                """, empresa, empleadoId, version, huella(codigo),
                crypto.cifrar(codigo.getBytes(StandardCharsets.UTF_8), asociado(empresa, empleadoId, version)), usuario);
        return new Vigente(version, codigo, Instant.now());
    }

    /** Lo que trae un QR leído en la tablet ("PRS1.código"); vacío si no es un gafete de esta empresa. */
    @Transactional(readOnly = true)
    public Optional<Leido> leer(String contenido) {
        if (contenido == null || !contenido.startsWith(PREFIJO) || contenido.length() > 80) {
            return Optional.empty();
        }
        String codigo = contenido.substring(PREFIJO.length()).trim();
        return jdbc.query("""
                SELECT g.empleado_id, g.version, g.revocado_en IS NULL AS vigente, e.activo
                FROM empleado_gafete g
                JOIN empleado e ON e.empleado_id = g.empleado_id
                WHERE g.token_hash = ?
                """, (rs, i) -> new Leido(rs.getLong("empleado_id"), rs.getInt("version"), rs.getBoolean("vigente"),
                rs.getBoolean("activo")), huella(codigo)).stream().findFirst();
    }

    @Transactional(readOnly = true)
    public List<ParaKiosco> paraKiosco(Long sucursalId) {
        if (!activo()) {
            return List.of();
        }
        return jdbc.query("""
                SELECT e.empleado_id, e.numero_empleado, g.token_hash, g.version,
                       trim(e.nombre || ' ' || e.apellido_paterno || ' ' || coalesce(e.apellido_materno, '')) AS nombre
                FROM empleado_gafete g
                JOIN empleado e ON e.empleado_id = g.empleado_id
                WHERE g.revocado_en IS NULL AND e.activo AND e.sucursal_id = ?
                ORDER BY e.numero_empleado
                """, (rs, i) -> new ParaKiosco(rs.getLong("empleado_id"), rs.getString("numero_empleado"),
                rs.getString("nombre"), rs.getString("token_hash"), rs.getInt("version")), sucursalId);
    }

    // ------------------------------------------------------------ ficha y foto

    @Transactional(readOnly = true)
    public GafeteEmpleadoDto estado(Long empleadoId) {
        alcance.exigir(empleadoId);
        var v = jdbc.query("""
                SELECT version, creado_en FROM empleado_gafete WHERE empleado_id = ? AND revocado_en IS NULL
                """, (rs, i) -> new Object[]{rs.getInt("version"), rs.getTimestamp("creado_en").toInstant()}, empleadoId)
                .stream().findFirst();
        String llave = llaveFoto(empleadoId);
        return new GafeteEmpleadoDto(v.map(x -> (Integer) x[0]).orElse(null), v.map(x -> (Instant) x[1]).orElse(null),
                llave == null ? null : fotos.urlTemporal(llave, Duration.ofMinutes(15)),
                ultimaFotoChecada(empleadoId).isPresent());
    }

    public GafeteEmpleadoDto subirFoto(Long empleadoId, byte[] jpeg) {
        alcance.exigir(empleadoId);
        if (jpeg == null || jpeg.length == 0) {
            throw BusinessException.badRequest("Falta la foto.");
        }
        if (jpeg.length > FOTO_MAX) {
            throw BusinessException.badRequest("La foto pesa más de 2 MB. Usa una más chica.");
        }
        if (jpeg.length < 3 || (jpeg[0] & 0xFF) != 0xFF || (jpeg[1] & 0xFF) != 0xD8) {
            throw BusinessException.badRequest("La foto debe ser JPG.");
        }
        guardarFoto(empleadoId, jpeg, "SUBIDA");
        return estado(empleadoId);
    }

    /** Toma la foto de su checada con rostro más reciente (se copia: la evidencia se depura sola). */
    public GafeteEmpleadoDto fotoDesdeChecada(Long empleadoId) {
        alcance.exigir(empleadoId);
        String llave = ultimaFotoChecada(empleadoId)
                .orElseThrow(() -> BusinessException.unprocessable("No hay checadas con rostro que tengan foto."));
        byte[] jpeg = fotos.leer(llave)
                .orElseThrow(() -> BusinessException.unprocessable("La foto de esa checada ya no está disponible."));
        guardarFoto(empleadoId, jpeg, "CHECADA");
        return estado(empleadoId);
    }

    public GafeteEmpleadoDto quitarFoto(Long empleadoId) {
        alcance.exigir(empleadoId);
        String llave = llaveFoto(empleadoId);
        if (llave != null) {
            jdbc.update("UPDATE empleado SET foto_credencial_key = NULL WHERE empleado_id = ?", empleadoId);
            fotos.borrar(List.of(llave));
            bitacora.registrar("FOTO_CREDENCIAL_QUITADA", "empleado", empleadoId, null, null);
        }
        return estado(empleadoId);
    }

    private void guardarFoto(Long empleadoId, byte[] jpeg, String origen) {
        String anterior = llaveFoto(empleadoId);
        String llave = "credenciales/" + TenantContext.require() + "/" + empleadoId + "/" + UUID.randomUUID() + ".jpg";
        fotos.guardarJpeg(llave, jpeg);
        jdbc.update("UPDATE empleado SET foto_credencial_key = ? WHERE empleado_id = ?", llave, empleadoId);
        if (anterior != null) {
            fotos.borrar(List.of(anterior));
        }
        bitacora.registrar("FOTO_CREDENCIAL", "empleado", empleadoId, null, Map.of("origen", origen));
    }

    private String llaveFoto(Long empleadoId) {
        return jdbc.query("SELECT foto_credencial_key FROM empleado WHERE empleado_id = ?",
                (rs, i) -> rs.getString(1), empleadoId).stream().filter(Objects::nonNull).findFirst().orElse(null);
    }

    private Optional<String> ultimaFotoChecada(Long empleadoId) {
        return jdbc.query("""
                SELECT foto_s3_key FROM checada
                WHERE empleado_id = ? AND metodo = 'FACIAL' AND foto_s3_key IS NOT NULL
                ORDER BY ts_checada DESC LIMIT 1
                """, (rs, i) -> rs.getString(1), empleadoId).stream().findFirst();
    }

    // ------------------------------------------------------------ credenciales

    /** PDF tamaño carta con 10 credenciales por hoja. Crea el gafete de quien no lo tenga todavía. */
    public byte[] credenciales(CredencialesRequest req) {
        Optional<Set<Long>> ver = alcance.empleados();
        List<Object> args = new ArrayList<>();
        String filtro;
        if (req.empleadoIds() != null && !req.empleadoIds().isEmpty()) {
            filtro = " AND e.empleado_id = ANY (?::bigint[])";
            args.add(arreglo(req.empleadoIds()));
        } else if (req.sucursalId() != null) {
            filtro = " AND e.sucursal_id = ?";
            args.add(req.sucursalId());
        } else {
            filtro = "";
        }
        if (ver.isPresent()) {
            filtro += " AND e.empleado_id = ANY (?::bigint[])";
            args.add(arreglo(ver.get()));
        }
        String empresa = jdbc.queryForObject(
                "SELECT coalesce(nombre_comercial, razon_social) FROM empresa WHERE empresa_id = ?", String.class,
                TenantContext.require());
        List<GafetePdf.Credencial> lista = new ArrayList<>();
        List<Object[]> filas = jdbc.query("""
                SELECT e.empleado_id, e.numero_empleado, e.foto_credencial_key, p.nombre AS puesto, s.nombre AS sucursal,
                       trim(e.nombre || ' ' || e.apellido_paterno || ' ' || coalesce(e.apellido_materno, '')) AS nombre
                FROM empleado e
                LEFT JOIN puesto p ON p.puesto_id = e.puesto_id
                LEFT JOIN sucursal s ON s.sucursal_id = e.sucursal_id
                WHERE e.activo
                """ + filtro + " ORDER BY s.nombre, e.numero_empleado", (rs, i) -> new Object[]{
                rs.getLong("empleado_id"), rs.getString("numero_empleado"), rs.getString("nombre"),
                rs.getString("puesto"), rs.getString("sucursal"), rs.getString("foto_credencial_key")}, args.toArray());
        if (filas.isEmpty()) {
            throw BusinessException.unprocessable("No hay empleados activos para imprimir.");
        }
        if (filas.size() > 2000) {
            throw BusinessException.badRequest("Son demasiadas credenciales para un archivo: filtra por sucursal.");
        }
        for (Object[] f : filas) {
            Long id = (Long) f[0];
            Vigente v = asegurar(id);
            byte[] foto = f[5] == null ? null : fotos.leer((String) f[5]).orElse(null);
            lista.add(new GafetePdf.Credencial(empresa, (String) f[2], (String) f[1], (String) f[3], (String) f[4],
                    v.version(), v.contenidoQr(), foto));
        }
        bitacora.registrar("CREDENCIALES_IMPRESAS", "empresa", TenantContext.require(), null,
                Map.of("credenciales", lista.size()));
        return GafetePdf.crear(lista);
    }

    // ------------------------------------------------------------ apoyo

    private void activoOError(Long empleadoId) {
        Boolean activo = jdbc.query("SELECT activo FROM empleado WHERE empleado_id = ?", (rs, i) -> rs.getBoolean(1),
                empleadoId).stream().findFirst().orElseThrow(() -> BusinessException.notFound("No existe el empleado."));
        if (!activo) {
            throw BusinessException.unprocessable("El empleado está dado de baja.");
        }
    }

    private static String asociado(Long empresa, Long empleado, int version) {
        return "gafete:" + empresa + ":" + empleado + ":" + version;
    }

    /** SHA-256 en hexadecimal del código (lo mismo calcula la tablet). */
    public static String huella(String codigo) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(codigo.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String arreglo(java.util.Collection<Long> ids) {
        return "{" + String.join(",", ids.stream().map(String::valueOf).toList()) + "}";
    }
}
