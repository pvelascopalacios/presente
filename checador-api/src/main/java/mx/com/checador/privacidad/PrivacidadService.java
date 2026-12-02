package mx.com.checador.privacidad;

import lombok.RequiredArgsConstructor;
import mx.com.checador.biometria.RostroService;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.acuerdo.AcuerdoVersion;
import mx.com.checador.domain.acuerdo.AcuerdoVersionRepository;
import mx.com.checador.domain.empleado.EmpleadoRepository;
import mx.com.checador.domain.organizacion.Empresa;
import mx.com.checador.domain.organizacion.EmpresaRepository;
import mx.com.checador.kiosco.ZonaHorariaService;
import mx.com.checador.privacidad.dto.*;
import mx.com.checador.security.CurrentUserService;
import mx.com.checador.tenant.TenantContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Aviso de privacidad integral (LFPDPPP) y revocación del consentimiento biométrico.
 * Al publicar un aviso nuevo se publica también una versión del acuerdo que lo incluye, para que cada
 * trabajador lo firme en la tablet (mismo flujo del acuerdo de registro).
 */
@Service
@Transactional
@RequiredArgsConstructor
public class PrivacidadService {

    /** Separa el texto del acuerdo del aviso que se le agrega. */
    static final String MARCA_AVISO = "\n\n——— AVISO DE PRIVACIDAD";
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final JdbcTemplate jdbc;
    private final AcuerdoVersionRepository acuerdoRepository;
    private final EmpresaRepository empresaRepository;
    private final EmpleadoRepository empleadoRepository;
    private final ZonaHorariaService zonas;
    private final CurrentUserService currentUser;
    private final RostroService rostroService;
    private final BitacoraService bitacora;

    @Value("${checador.consola.dominio-base:}")
    private String dominioBase;

    @Transactional(readOnly = true)
    public PrivacidadDto estado() {
        List<AvisoDto> todos = avisos();
        AvisoDto vigente = todos.isEmpty() ? null : todos.get(0);
        int empleados = (int) empleadoRepository.buscar("", 0L).stream().filter(e -> Boolean.TRUE.equals(e.getActivo())).count();
        int firmaron = 0;
        if (vigente != null) {
            Integer n = jdbc.queryForObject("""
                    SELECT count(DISTINCT f.empleado_id)
                    FROM empleado_acuerdo f
                    JOIN acuerdo_version a ON a.acuerdo_version_id = f.acuerdo_version_id
                    JOIN empleado e ON e.empleado_id = f.empleado_id AND e.activo
                    WHERE a.aviso_privacidad_id = ?
                    """, Integer.class, vigente.avisoPrivacidadId());
            firmaron = n == null ? 0 : n;
        }
        return new PrivacidadDto(vigente, todos.size() > 1 ? todos.subList(1, todos.size()) : List.of(),
                ligaPublica(), firmaron, empleados);
    }

    /** Publica una versión nueva del aviso y, si hay acuerdo vigente, una versión del acuerdo que lo incluye. */
    public PrivacidadDto publicar(AvisoRequest req) {
        Long empresaId = TenantContext.require();
        Long usuarioId = currentUser.requerido().usuarioId();
        int version = Optional.ofNullable(jdbc.queryForObject(
                "SELECT max(version) FROM aviso_privacidad", Integer.class)).orElse(0) + 1;
        LocalDate hoy = LocalDate.now(zonas.deEmpresa(empresaId));
        String texto = PlantillaAviso.texto(req, version, hoy, ligaPublica());

        Long avisoId = jdbc.queryForObject("""
                INSERT INTO aviso_privacidad (empresa_id, version, responsable, domicilio, correo_arco, encargado,
                                              texto, texto_hash, publicado_por)
                VALUES (?, ?, ?, ?, lower(?), ?, ?, encode(sha256(convert_to(?, 'UTF8')), 'hex'), ?)
                RETURNING aviso_privacidad_id
                """, Long.class, empresaId, version, req.responsable().trim(), req.domicilio().trim(),
                req.correoArco().trim(), req.encargado().trim(), texto, texto, usuarioId);

        // La liga del aviso en Datos de la empresa apunta a la página pública si no tenía otra.
        Empresa e = empresaRepository.findById(empresaId).orElseThrow();
        if (e.getAvisoPrivacidadUrl() == null && ligaPublica() != null) {
            e.setAvisoPrivacidadUrl(ligaPublica());
            empresaRepository.save(e);
        }

        acuerdoRepository.vigente(hoy).ifPresent(a -> {
            AcuerdoVersion nueva = new AcuerdoVersion();
            nueva.setEmpresaId(empresaId);
            nueva.setVersion(versionAcuerdo(a.getVersion(), version));
            nueva.setTitulo(a.getTitulo());
            nueva.setTexto(conAviso(a.getTexto(), version, texto));
            nueva.setVigenteDesde(hoy);
            nueva.setCreadoPor(usuarioId);
            nueva.setAvisoPrivacidadId(avisoId);
            acuerdoRepository.saveAndFlush(nueva);
        });
        bitacora.registrar("AVISO_PRIVACIDAD_PUBLICADO", "aviso_privacidad", avisoId, null,
                Map.of("version", version));
        return estado();
    }

    /** El aviso vigente para agregarlo a un acuerdo que publica RH (null si aún no hay aviso). */
    @Transactional(readOnly = true)
    public Optional<AvisoDto> vigente() {
        List<AvisoDto> l = avisos();
        return l.isEmpty() ? Optional.empty() : Optional.of(l.get(0));
    }

    /** Agrega (o reemplaza) el aviso al final del texto de un acuerdo. */
    public static String conAviso(String textoAcuerdo, int version, String textoAviso) {
        int i = textoAcuerdo.indexOf(MARCA_AVISO);
        String base = i >= 0 ? textoAcuerdo.substring(0, i) : textoAcuerdo;
        return base.stripTrailing() + MARCA_AVISO + " (versión " + version + ") ———\n\n" + textoAviso;
    }

    // ---------------- Revocación del consentimiento ----------------

    public RevocacionDto revocar(RevocacionRequest req) {
        empleadoRepository.findById(req.empleadoId())
                .orElseThrow(() -> BusinessException.notFound("El empleado no existe."));
        if (req.fechaSolicitud().isAfter(LocalDate.now(zonas.deEmpresa(TenantContext.require())))) {
            throw BusinessException.badRequest("La fecha de la solicitud no puede ser futura.");
        }
        Long id = jdbc.queryForObject("""
                INSERT INTO consentimiento_revocacion (empresa_id, empleado_id, fecha_solicitud, medio, nota, registrado_por)
                VALUES (?, ?, ?, ?, ?, ?) RETURNING consentimiento_revocacion_id
                """, Long.class, TenantContext.require(), req.empleadoId(), Date.valueOf(req.fechaSolicitud()),
                req.medio(), req.nota() == null || req.nota().isBlank() ? null : req.nota().trim(),
                currentUser.requerido().usuarioId());
        rostroService.borrar(req.empleadoId(), "Revocación del consentimiento (" + FECHA.format(req.fechaSolicitud()) + ")");
        bitacora.registrar("REVOCACION_CONSENTIMIENTO", "empleado", req.empleadoId(), null,
                Map.of("fechaSolicitud", req.fechaSolicitud().toString(), "medio", req.medio()));
        return revocaciones(req.empleadoId()).stream().filter(r -> r.revocacionId().equals(id)).findFirst().orElseThrow();
    }

    @Transactional(readOnly = true)
    public List<RevocacionDto> revocaciones(Long empleadoId) {
        return jdbc.query("""
                SELECT r.consentimiento_revocacion_id, r.fecha_solicitud, r.medio, r.nota, r.registrado_en,
                       coalesce(u.nombre_mostrado, u.correo) AS quien
                FROM consentimiento_revocacion r
                LEFT JOIN usuario u ON u.usuario_id = r.registrado_por
                WHERE r.empleado_id = ?
                ORDER BY r.registrado_en DESC
                """, (rs, i) -> new RevocacionDto(rs.getLong(1), rs.getDate(2).toLocalDate(), rs.getString(3),
                rs.getString(4), rs.getString(6), rs.getTimestamp(5).toInstant()), empleadoId);
    }

    // -----------------------------------------------------------------

    private List<AvisoDto> avisos() {
        return jdbc.query("""
                SELECT a.aviso_privacidad_id, a.version, a.responsable, a.domicilio, a.correo_arco, a.encargado,
                       a.texto, a.texto_hash, a.publicado_en, coalesce(u.nombre_mostrado, u.correo) AS quien
                FROM aviso_privacidad a
                LEFT JOIN usuario u ON u.usuario_id = a.publicado_por
                ORDER BY a.version DESC
                """, (rs, i) -> new AvisoDto(rs.getLong(1), rs.getInt(2), rs.getString(3), rs.getString(4),
                rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getTimestamp(9).toInstant(),
                rs.getString(10)));
    }

    /** Liga pública del aviso: https://<clave>.<dominio>/aviso (null sin dominio configurado). */
    private String ligaPublica() {
        if (dominioBase == null || dominioBase.isBlank()) {
            return null;
        }
        return empresaRepository.findById(TenantContext.require())
                .map(e -> "https://" + e.getClave() + "." + dominioBase + "/aviso")
                .orElse(null);
    }

    /** "1.0" + aviso 2 → "1.0-AP2" (si ya traía -APn se reemplaza). Máx. 20 caracteres. */
    static String versionAcuerdo(String actual, int aviso) {
        String base = actual.replaceAll("-AP\\d+$", "");
        String v = base + "-AP" + aviso;
        return v.length() <= 20 ? v : v.substring(v.length() - 20);
    }
}
