package mx.com.checador.checada;

import lombok.RequiredArgsConstructor;
import mx.com.checador.security.AlcanceService;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.checada.dto.ChecadaDto;
import mx.com.checador.checada.dto.RevisionRequest;
import mx.com.checador.checada.dto.VerificacionDto;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.checada.*;
import mx.com.checador.domain.dispositivo.Dispositivo;
import mx.com.checador.domain.dispositivo.DispositivoRepository;
import mx.com.checador.domain.empleado.Empleado;
import mx.com.checador.domain.empleado.EmpleadoRepository;
import mx.com.checador.jornada.JornadaRecalculo;
import mx.com.checador.kiosco.ZonaHorariaService;
import mx.com.checador.security.CurrentUserService;
import mx.com.checador.storage.FotoStorage;
import mx.com.checador.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional
@RequiredArgsConstructor
public class ChecadaPanelService {

    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final Duration VIGENCIA_FOTO = Duration.ofMinutes(10);

    private final AlcanceService alcance;
    private final ChecadaRepository repository;
    private final ChecadaRevisionRepository revisionRepository;
    private final ChecadaCorreccionRepository correccionRepository;
    private final EmpleadoRepository empleadoRepository;
    private final DispositivoRepository dispositivoRepository;
    private final ZonaHorariaService zonas;
    private final FotoStorage fotos;
    private final CurrentUserService currentUser;
    private final BitacoraService bitacora;
    private final JdbcTemplate jdbcTemplate;
    private final JornadaRecalculo jornadaRecalculo;
    private final EnteradoService enterados;

    /** Checadas de un día (hora local de la empresa). empleadoId opcional. */
    @Transactional(readOnly = true)
    public List<ChecadaDto> delDia(LocalDate fecha, Long empleadoId) {
        ZoneId zona = zonas.deEmpresa(TenantContext.require());
        Instant desde = fecha.atStartOfDay(zona).toInstant();
        Instant hasta = fecha.plusDays(1).atStartOfDay(zona).toInstant();
        alcance.exigir(empleadoId);
        return alcance.filtrar(dtos(repository.enRango(desde, hasta, empleadoId == null ? 0L : empleadoId), zona),
                ChecadaDto::empleadoId);
    }

    @Transactional(readOnly = true)
    public List<ChecadaDto> porRevisar() {
        return dtos(repository.porRevisar(), zonas.deEmpresa(TenantContext.require()));
    }

    public ChecadaDto revisar(Long checadaId, RevisionRequest req) {
        Checada c = repository.findById(checadaId)
                .orElseThrow(() -> BusinessException.notFound("La checada no existe."));
        if (!Boolean.TRUE.equals(c.getRequiereRevision())) {
            throw BusinessException.unprocessable("Esta checada no requiere revisión.");
        }
        if (revisionRepository.existeParaChecada(checadaId)) {
            throw BusinessException.conflict("Esta checada ya fue revisada.");
        }
        String comentario = req.comentario() == null ? null : req.comentario().trim();
        if (req.estado() == ChecadaRevision.Estado.RECHAZADA && (comentario == null || comentario.length() < 5)) {
            throw BusinessException.badRequest("Para rechazar, explica el motivo.");
        }
        ChecadaRevision r = new ChecadaRevision();
        r.setEmpresaId(c.getEmpresaId());
        r.setChecadaId(checadaId);
        r.setEstado(req.estado());
        r.setComentario(comentario);
        r.setRevisadoPor(currentUser.requerido().usuarioId());
        revisionRepository.saveAndFlush(r);
        if (req.estado() == ChecadaRevision.Estado.RECHAZADA) {
            // Una checada rechazada deja de contar para la jornada.
            jornadaRecalculo.alConfirmar(c.getEmpleadoId(), c.getTsChecada());
        }
        bitacora.registrar("REVISION_" + req.estado().name(), "checada", checadaId, null,
                Map.of("folio", c.getFolio(), "comentario", Objects.toString(comentario, "")));
        return dtos(List.of(c), zonas.deEmpresa(c.getEmpresaId())).get(0);
    }

    /** Recalcula toda la cadena de hashes de la empresa en la base. */
    @Transactional(readOnly = true)
    public VerificacionDto verificarCadena() {
        return jdbcTemplate.queryForObject(
                "SELECT total, integra, primer_folio_invalido, detalle FROM checada_verificar_cadena()",
                (rs, i) -> new VerificacionDto(rs.getLong("total"), rs.getBoolean("integra"),
                        (Long) rs.getObject("primer_folio_invalido", Long.class), rs.getString("detalle")));
    }

    List<ChecadaDto> dtos(List<Checada> checadas, ZoneId zona) {
        if (checadas.isEmpty()) {
            return List.of();
        }
        List<Long> ids = checadas.stream().map(Checada::getChecadaId).toList();
        Map<Long, ChecadaRevision> revisiones = revisionRepository.deChecadas(ids).stream()
                .collect(Collectors.toMap(ChecadaRevision::getChecadaId, Function.identity()));
        Set<Long> anuladas = new HashSet<>(correccionRepository.anuladasEntre(ids));
        Map<Long, Empleado> empleados = empleadoRepository.findAllById(
                        checadas.stream().map(Checada::getEmpleadoId).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(Empleado::getEmpleadoId, Function.identity()));
        List<Dispositivo> todos = dispositivoRepository.findAll();
        Map<Long, String> dispositivos = todos.stream()
                .collect(Collectors.toMap(Dispositivo::getDispositivoId, ChecadaPanelService::nombreAparato));
        // Celulares (personales o de cuadrilla): sus checadas llevan ubicación y la etiqueta "Móvil".
        Set<Long> personales = todos.stream().filter(d -> !"TABLET".equals(d.getTipo()))
                .map(Dispositivo::getDispositivoId).collect(Collectors.toSet());
        Map<Long, ChecadaDto.UbicacionDto> ubicaciones = ubicaciones(ids);

        Map<Long, String> enterado = enterados.estados(checadas.stream().map(Checada::getCorreccionId)
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet()));
        return checadas.stream().map(c -> {
            Empleado e = empleados.get(c.getEmpleadoId());
            ZonedDateTime local = c.getTsChecada().atZone(zona);
            String estado;
            if (!Boolean.TRUE.equals(c.getRequiereRevision())) {
                estado = "AUTOMATICA";
            } else if (revisiones.containsKey(c.getChecadaId())) {
                estado = revisiones.get(c.getChecadaId()).getEstado().name();
            } else {
                estado = "POR_REVISAR";
            }
            return new ChecadaDto(c.getChecadaId(), c.getFolio(), c.getEmpleadoId(),
                    e == null ? null : e.getNumeroEmpleado(), e == null ? null : e.getNombreCompleto(),
                    c.getTipo(), c.getMetodo(), c.getTsChecada(), FECHA.format(local), HORA.format(local),
                    Boolean.TRUE.equals(c.getSinConexion()),
                    c.getDispositivoId() == null ? null : dispositivos.get(c.getDispositivoId()),
                    estado, c.getMotivoRevision(), anuladas.contains(c.getChecadaId()),
                    c.getFotoS3Key() == null || fotoDepurada(e, c) ? null : fotos.urlTemporal(c.getFotoS3Key(), VIGENCIA_FOTO),
                    c.getScoreRostro() == null ? null : c.getScoreRostro().doubleValue(),
                    c.getCorreccionId(),
                    c.getCorreccionId() == null ? null : enterado.get(c.getCorreccionId()),
                    c.getDispositivoId() != null && personales.contains(c.getDispositivoId()),
                    ubicaciones.get(c.getChecadaId()),
                    c.getTsServidor(),
                    c.getTsServidor() == null ? null : HORA.format(c.getTsServidor().atZone(zona)),
                    c.getPruebaVida());
        }).toList();
    }

    private static String nombreAparato(Dispositivo d) {
        if ("PERSONAL".equals(d.getTipo())) {
            return "Celular personal";
        }
        if ("CUADRILLA".equals(d.getTipo())) {
            return (d.getNombre() == null || d.getNombre().isBlank() ? d.getCodigo() : d.getNombre()) + " · cuadrilla";
        }
        return d.getCodigo();
    }

    private Map<Long, ChecadaDto.UbicacionDto> ubicaciones(List<Long> ids) {
        Map<Long, ChecadaDto.UbicacionDto> m = new HashMap<>();
        // Con cada ubicación va la de la checada anterior del mismo empleado (para el salto en el mapa).
        jdbcTemplate.query("""
                SELECT u.checada_id, u.latitud, u.longitud, u.precision_m, u.direccion, u.simulada,
                       u.zona, u.distancia_m, u.zona_radio_m,
                       a.latitud AS a_latitud, a.longitud AS a_longitud, a.direccion AS a_direccion, a.ts_checada AS a_ts
                FROM checada_ubicacion u
                JOIN checada c ON c.empresa_id = u.empresa_id AND c.checada_id = u.checada_id
                LEFT JOIN LATERAL (
                    SELECT ua.latitud, ua.longitud, ua.direccion, ca.ts_checada
                    FROM checada ca
                    JOIN checada_ubicacion ua ON ua.empresa_id = ca.empresa_id AND ua.checada_id = ca.checada_id
                    WHERE ca.empleado_id = c.empleado_id AND ca.ts_checada < c.ts_checada
                    ORDER BY ca.ts_checada DESC
                    LIMIT 1
                ) a ON true
                WHERE u.checada_id = ANY (?)
                """, rs -> {
            java.math.BigDecimal p = rs.getBigDecimal("precision_m");
            Boolean simulada = (Boolean) rs.getObject("simulada");
            java.math.BigDecimal aLat = rs.getBigDecimal("a_latitud");
            java.sql.Timestamp aTs = rs.getTimestamp("a_ts");
            ChecadaDto.UbicacionAnteriorDto anterior = aLat == null || aTs == null ? null
                    : new ChecadaDto.UbicacionAnteriorDto(aLat.doubleValue(), rs.getBigDecimal("a_longitud").doubleValue(),
                    rs.getString("a_direccion"), aTs.toInstant());
            m.put(rs.getLong("checada_id"), new ChecadaDto.UbicacionDto(rs.getDouble("latitud"),
                    rs.getDouble("longitud"), p == null ? null : p.doubleValue(), rs.getString("direccion"),
                    simulada, anterior, rs.getString("zona"),
                    rs.getBigDecimal("distancia_m") == null ? null : rs.getBigDecimal("distancia_m").doubleValue(),
                    (Integer) rs.getObject("zona_radio_m", Integer.class)));
        }, (Object) ids.toArray(new Long[0]));
        return m;
    }

    /** Fotos borradas un año después de la baja (art. 804 LFT): la checada sigue, la foto ya no. */
    private static boolean fotoDepurada(Empleado e, Checada c) {
        return e != null && e.getFotosDepuradasEn() != null && c.getTsChecada().isBefore(e.getFotosDepuradasEn());
    }
}
