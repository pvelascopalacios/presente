package mx.com.checador.portal;

import lombok.RequiredArgsConstructor;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.empleado.Empleado;
import mx.com.checador.domain.empleado.EmpleadoRepository;
import mx.com.checador.domain.incidencia.TipoIncidencia;
import mx.com.checador.domain.incidencia.TipoIncidenciaRepository;
import mx.com.checador.domain.organizacion.Empresa;
import mx.com.checador.domain.organizacion.EmpresaRepository;
import mx.com.checador.incidencia.IncidenciaService;
import mx.com.checador.incidencia.VacacionesService;
import mx.com.checador.incidencia.dto.IncidenciaDto;
import mx.com.checador.jornada.JornadaService;
import mx.com.checador.jornada.dto.JornadaDiaDto;
import mx.com.checador.portal.PortalDtos.*;
import mx.com.checador.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

/**
 * Lo que el empleado ve y pide en su portal. Todo es solo de él: el empleado sale del token,
 * nunca de la petición. Cada consulta revisa que su acceso siga activo.
 */
@Service
@Transactional
@RequiredArgsConstructor
public class PortalService {

    private static final int MAX_DIAS_CONSULTA = 62;

    private final PortalAuthService auth;
    private final EmpleadoRepository empleadoRepository;
    private final EmpresaRepository empresaRepository;
    private final TipoIncidenciaRepository tipoRepository;
    private final JornadaService jornadas;
    private final IncidenciaService incidencias;
    private final VacacionesService vacaciones;
    private final JdbcTemplate jdbc;
    private final BitacoraService bitacora;

    // ---------------------------------------------------------------- consultar

    @Transactional(readOnly = true)
    public ResumenDto resumen() {
        Empleado e = yo();
        LocalDate hoy = hoy(e);
        LocalDate lunes = hoy.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        SemanaDto semana = semana(e, lunes, lunes.plusDays(6));
        DiaDto diaHoy = semana.dias().stream().filter(d -> d.fecha().equals(hoy)).findFirst().orElse(null);
        List<SolicitudDto> recientes = solicitudes(e).stream().limit(5).toList();
        return new ResumenDto(auth.empleadoDto(e), diaHoy, semana, vacacionesDe(e), recientes);
    }

    @Transactional(readOnly = true)
    public SemanaDto dias(LocalDate desde, LocalDate hasta) {
        Empleado e = yo();
        LocalDate hoy = hoy(e);
        LocalDate d = desde != null ? desde : hoy.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate h = hasta != null ? hasta : d.plusDays(6);
        if (h.isBefore(d)) {
            throw BusinessException.badRequest("La fecha final no puede ser anterior a la inicial.");
        }
        if (ChronoUnit.DAYS.between(d, h) >= MAX_DIAS_CONSULTA) {
            throw BusinessException.badRequest("Consulta hasta " + MAX_DIAS_CONSULTA + " días a la vez.");
        }
        return semana(e, d, h);
    }

    @Transactional(readOnly = true)
    public VacacionesDto vacaciones() {
        return vacacionesDe(yo());
    }

    @Transactional(readOnly = true)
    public List<SolicitudDto> solicitudes() {
        return solicitudes(yo());
    }

    @Transactional(readOnly = true)
    public List<TipoDto> tipos() {
        yo();
        return tipoRepository.findAll().stream()
                .filter(t -> Boolean.TRUE.equals(t.getActivo()))
                .sorted(Comparator.comparing((TipoIncidencia t) -> !Boolean.TRUE.equals(t.getDescuentaVacaciones()))
                        .thenComparing(TipoIncidencia::getNombre))
                .map(t -> new TipoDto(t.getTipoIncidenciaId(), t.getNombre(), Boolean.TRUE.equals(t.getRequiereFolio()),
                        Boolean.TRUE.equals(t.getDescuentaVacaciones())))
                .toList();
    }

    @Transactional(readOnly = true)
    public int diasLaborables(LocalDate desde, LocalDate hasta) {
        Empleado e = yo();
        return incidencias.diasLaborables(e.getEmpleadoId(), desde, hasta);
    }

    // ---------------------------------------------------------------- pedir

    public SolicitudDto pedir(PedirRequest req) {
        Empleado e = yo();
        IncidenciaDto i = incidencias.crearDesdePortal(e.getEmpleadoId(), req.tipoIncidenciaId(), req.fechaInicio(),
                req.fechaFin(), req.folio(), req.comentario());
        return solicitud(i);
    }

    public SolicitudDto cancelar(Long incidenciaId) {
        Empleado e = yo();
        return solicitud(incidencias.cancelarDesdePortal(e.getEmpleadoId(), incidenciaId));
    }

    public SolicitudDto aclarar(AclaracionRequest req) {
        Empleado e = yo();
        LocalDate hoy = hoy(e);
        if (req.fecha().isAfter(hoy)) {
            throw BusinessException.badRequest("Solo puedes aclarar días que ya pasaron o el de hoy.");
        }
        if (req.fecha().isBefore(hoy.minusDays(90))) {
            throw BusinessException.badRequest("Solo puedes aclarar días de los últimos 90 días.");
        }
        Integer pendientes = jdbc.queryForObject(
                "SELECT count(*) FROM aclaracion WHERE empleado_id = ? AND fecha = ? AND estado = 'PENDIENTE'",
                Integer.class, e.getEmpleadoId(), Date.valueOf(req.fecha()));
        if (pendientes != null && pendientes > 0) {
            throw BusinessException.conflict("Ya enviaste una aclaración de ese día; RH te responderá pronto.");
        }
        Long id = jdbc.queryForObject("""
                INSERT INTO aclaracion (empresa_id, empleado_id, fecha, mensaje) VALUES (?, ?, ?, ?)
                RETURNING aclaracion_id
                """, Long.class, TenantContext.require(), e.getEmpleadoId(), Date.valueOf(req.fecha()), req.mensaje().trim());
        bitacora.registrar(null, "ACLARACION", "aclaracion", id, null, Map.of("fecha", req.fecha().toString()));
        return aclaraciones(e, id).get(0);
    }

    // ---------------------------------------------------------------- ayudas

    /** El empleado de la sesión, con su acceso todavía activo. */
    private Empleado yo() {
        Long id = PortalSesion.empleadoId();
        Empleado e = empleadoRepository.findById(id).orElse(null);
        Map<String, Object> a = e == null ? null : auth.acceso(id);
        if (e == null || a == null || !Boolean.TRUE.equals(e.getActivo()) || !Boolean.TRUE.equals(a.get("activo"))
                || a.get("password_hash") == null) {
            throw BusinessException.unauthorized("Tu acceso al portal ya no está activo.");
        }
        return e;
    }

    private LocalDate hoy(Empleado e) {
        String zona = empresaRepository.findById(e.getEmpresaId()).map(Empresa::getZonaHoraria).orElse("America/Mexico_City");
        return LocalDate.now(ZoneId.of(zona));
    }

    private SemanaDto semana(Empleado e, LocalDate desde, LocalDate hasta) {
        LocalDate hoy = hoy(e);
        LocalDate topeLista = hasta.isAfter(hoy) ? hoy : hasta;
        List<JornadaDiaDto> lista = topeLista.isBefore(desde) ? List.of()
                : jornadas.listar(desde, topeLista, e.getEmpleadoId());
        Set<LocalDate> conAclaracion = new HashSet<>(jdbc.queryForList(
                "SELECT fecha FROM aclaracion WHERE empleado_id = ? AND estado = 'PENDIENTE' AND fecha BETWEEN ? AND ?",
                LocalDate.class, e.getEmpleadoId(), Date.valueOf(desde), Date.valueOf(hasta)));
        // Días futuros con incidencia aprobada o pedida (vacaciones que vienen): se muestran también.
        Map<LocalDate, String> futuras = new HashMap<>();
        if (hasta.isAfter(hoy)) {
            for (IncidenciaDto i : incidencias.listar(null, hoy.plusDays(1), hasta, e.getEmpleadoId())) {
                if (!"APROBADA".equals(i.estado()) && !"SOLICITADA".equals(i.estado())) {
                    continue;
                }
                for (LocalDate d = i.fechaInicio(); !d.isAfter(i.fechaFin()); d = d.plusDays(1)) {
                    if (d.isAfter(hoy) && !d.isAfter(hasta)) {
                        futuras.put(d, i.tipo() + ("SOLICITADA".equals(i.estado()) ? " (en revisión)" : ""));
                    }
                }
            }
        }
        List<DiaDto> dias = new ArrayList<>();
        for (JornadaDiaDto j : lista) {
            dias.add(new DiaDto(j.fecha(), j.estado(), j.turno(), j.entrada(), j.salida(), j.minutosTrabajados(),
                    j.minutosRetardo(), j.minutosExtra(), j.incidencia(), conAclaracion.contains(j.fecha())));
        }
        futuras.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(f ->
                dias.add(new DiaDto(f.getKey(), "INCIDENCIA", null, null, null, 0, 0, 0, f.getValue(), false)));
        dias.sort(Comparator.comparing(DiaDto::fecha));
        int trabajados = lista.stream().mapToInt(JornadaDiaDto::minutosTrabajados).sum();
        int retardos = (int) lista.stream().filter(j -> j.minutosRetardo() > 0).count();
        int extra = lista.stream().mapToInt(JornadaDiaDto::minutosExtra).sum();
        int faltas = (int) lista.stream().filter(j -> "FALTA".equals(j.estado())).count();
        return new SemanaDto(desde, hasta, trabajados, retardos, extra, faltas, dias);
    }

    private VacacionesDto vacacionesDe(Empleado e) {
        mx.com.checador.incidencia.dto.VacacionesDto v = vacaciones.saldo(e.getEmpleadoId());
        LocalDate inicioAnio = hoy(e).withDayOfYear(1);
        List<IncidenciaDto> recientes = v.vacaciones().stream()
                .filter(i -> !i.fechaFin().isBefore(inicioAnio.minusYears(1)))
                .filter(i -> !"CANCELADA".equals(i.estado()))
                .toList();
        return new VacacionesDto(v.disponibles(), v.enTramite(), v.tomados(), v.ganados() + v.ajustes(), v.aniosCumplidos(),
                v.proximoAniversario(), v.diasProximoPeriodo(), recientes);
    }

    private List<SolicitudDto> solicitudes(Empleado e) {
        LocalDate hoy = hoy(e);
        List<SolicitudDto> l = new ArrayList<>();
        for (IncidenciaDto i : incidencias.listar(null, hoy.minusDays(400), hoy.plusDays(400), e.getEmpleadoId())) {
            l.add(solicitud(i));
        }
        l.addAll(aclaraciones(e, null));
        l.sort(Comparator.comparing(SolicitudDto::creadoEn, Comparator.nullsLast(Comparator.reverseOrder())));
        return l;
    }

    private SolicitudDto solicitud(IncidenciaDto i) {
        String estado = switch (i.estado()) {
            case "SOLICITADA" -> "EN_REVISION";
            default -> i.estado();
        };
        String respuesta = "CANCELADA".equals(i.estado()) ? i.motivoCancelacion() : i.comentarioResolucion();
        return new SolicitudDto("INCIDENCIA", i.incidenciaId(), i.tipo(), i.fechaInicio(), i.fechaFin(), i.diasLaborables(),
                estado, i.motivo(), respuesta, i.creadoEn(), "SOLICITADA".equals(i.estado()));
    }

    private List<SolicitudDto> aclaraciones(Empleado e, Long soloId) {
        return jdbc.query("""
                SELECT aclaracion_id, fecha, mensaje, estado, respuesta, creado_en
                FROM aclaracion
                WHERE empleado_id = ? AND (? = 0 OR aclaracion_id = ?)
                ORDER BY creado_en DESC
                LIMIT 50
                """, (rs, n) -> new SolicitudDto("ACLARACION", rs.getLong("aclaracion_id"), "Aclaración",
                        rs.getDate("fecha").toLocalDate(), rs.getDate("fecha").toLocalDate(), 0,
                        "PENDIENTE".equals(rs.getString("estado")) ? "EN_REVISION" : "RESPONDIDA",
                        rs.getString("mensaje"), rs.getString("respuesta"), rs.getTimestamp("creado_en").toInstant(), false),
                e.getEmpleadoId(), soloId == null ? 0L : soloId, soloId == null ? 0L : soloId);
    }
}
