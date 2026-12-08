package mx.com.checador.incidencia;

import lombok.RequiredArgsConstructor;
import mx.com.checador.security.AlcanceService;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.empleado.Empleado;
import mx.com.checador.domain.empleado.EmpleadoRepository;
import mx.com.checador.domain.incidencia.*;
import mx.com.checador.domain.seguridad.Permiso;
import mx.com.checador.domain.seguridad.Rol;
import mx.com.checador.incidencia.dto.IncidenciaDto;
import mx.com.checador.incidencia.dto.IncidenciaRequest;
import mx.com.checador.jornada.JornadaRecalculo;
import mx.com.checador.jornada.JornadaService;
import mx.com.checador.security.CurrentUser;
import mx.com.checador.security.CurrentUserService;
import mx.com.checador.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Incidencias: RH las captura ya aprobadas; un jefe de área las solicita para su gente y RH resuelve.
 * Una aprobada cambia la jornada de esos días (dejan de ser FALTA). Nunca se borran: se rechazan o cancelan.
 */
@Service
@Transactional
@RequiredArgsConstructor
public class IncidenciaService {

    private static final DateTimeFormatter DIA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final AlcanceService alcance;
    private final IncidenciaRepository repository;
    private final TipoIncidenciaRepository tipoRepository;
    private final EmpleadoRepository empleadoRepository;
    private final VacacionesService vacaciones;
    private final JornadaService jornadas;
    private final JornadaRecalculo recalculo;
    private final CurrentUserService currentUser;
    private final BitacoraService bitacora;
    private final JdbcTemplate jdbcTemplate;

    @Transactional(readOnly = true)
    public List<IncidenciaDto> listar(Incidencia.Estado estado, LocalDate desde, LocalDate hasta, Long empleadoId) {
        alcance.exigir(empleadoId);
        return alcance.filtrar(dtos(repository.listar(estado == null ? "" : estado.name(), desde, hasta,
                empleadoId == null ? 0L : empleadoId)), IncidenciaDto::empleadoId);
    }

    @Transactional(readOnly = true)
    public IncidenciaDto obtener(Long id) {
        Incidencia i = incidencia(id);
        alcance.exigir(i.getEmpleadoId());
        return dtos(List.of(i)).get(0);
    }

    /** Para el formulario: cuántos días laborables cubre un periodo según el turno del empleado. */
    @Transactional(readOnly = true)
    public int diasLaborables(Long empleadoId, LocalDate desde, LocalDate hasta) {
        if (hasta.isBefore(desde) || ChronoUnit.DAYS.between(desde, hasta) >= 366) {
            return 0;
        }
        Empleado e = empleadoRepository.findById(empleadoId)
                .orElseThrow(() -> BusinessException.notFound("El empleado no existe."));
        return jornadas.diasLaborables(e, desde, hasta);
    }

    public IncidenciaDto crear(IncidenciaRequest req) {
        CurrentUser yo = currentUser.requerido();
        Empleado e = empleadoRepository.findById(req.empleadoId())
                .orElseThrow(() -> BusinessException.badRequest("El empleado no existe."));
        if (!Boolean.TRUE.equals(e.getActivo())) {
            throw BusinessException.unprocessable("El empleado está dado de baja.");
        }
        alcance.exigir(e.getEmpleadoId());
        TipoIncidencia tipo = tipoRepository.findById(req.tipoIncidenciaId())
                .filter(t -> Boolean.TRUE.equals(t.getActivo()))
                .orElseThrow(() -> BusinessException.badRequest("El tipo de incidencia no existe o está inactivo."));

        LocalDate ini = req.fechaInicio(), fin = req.fechaFin();
        if (fin.isBefore(ini)) {
            throw BusinessException.badRequest("La fecha de fin no puede ser anterior a la de inicio.");
        }
        if (ChronoUnit.DAYS.between(ini, fin) >= 366) {
            throw BusinessException.badRequest("Una incidencia no puede durar más de un año; divídela en periodos.");
        }
        if (ini.isBefore(e.getFechaIngreso())) {
            throw BusinessException.unprocessable("La incidencia empieza antes de la fecha de ingreso del empleado ("
                    + DIA.format(e.getFechaIngreso()) + ").");
        }
        String folio = req.folio() == null || req.folio().isBlank() ? null : req.folio().trim();
        if (Boolean.TRUE.equals(tipo.getRequiereFolio()) && folio == null) {
            throw BusinessException.badRequest("Para " + tipo.getNombre().toLowerCase() + " captura el folio.");
        }
        validarSinTraslape(e.getEmpleadoId(), ini, fin, 0L);

        int dias = jornadas.diasLaborables(e, ini, fin);
        if (dias == 0) {
            throw BusinessException.unprocessable("En esas fechas el empleado no tiene días laborables.");
        }
        if (Boolean.TRUE.equals(tipo.getDescuentaVacaciones())) {
            validarSaldo(e, dias, 0L);
        }

        Incidencia i = new Incidencia();
        i.setEmpresaId(TenantContext.require());
        i.setEmpleadoId(e.getEmpleadoId());
        i.setTipoIncidenciaId(tipo.getTipoIncidenciaId());
        i.setFechaInicio(ini);
        i.setFechaFin(fin);
        i.setDiasLaborables((short) dias);
        i.setFolio(folio);
        i.setMotivo(req.motivo().trim());
        i.setSolicitadoPor(yo.usuarioId());
        // Quien puede aprobar la registra ya aprobada; los demás la mandan a revisión.
        boolean directa = yo.puede(Permiso.INCIDENCIAS_APROBAR);
        if (directa) {
            i.setEstado(Incidencia.Estado.APROBADA);
            i.setResueltoPor(yo.usuarioId());
            i.setResueltoEn(Instant.now());
        } else {
            i.setEstado(Incidencia.Estado.SOLICITADA);
        }
        i = repository.saveAndFlush(i);
        IncidenciaDto dto = dtos(List.of(i)).get(0);
        bitacora.registrar(directa ? "ALTA" : "SOLICITUD", "incidencia", i.getIncidenciaId(), null, dto);
        if (directa) {
            recalculo.alConfirmarPeriodo(e.getEmpleadoId(), ini, fin);
        }
        return dto;
    }

    public IncidenciaDto resolver(Long id, boolean aprobar, String comentario) {
        Incidencia i = incidencia(id);
        alcance.exigir(i.getEmpleadoId());
        if (i.getEstado() != Incidencia.Estado.SOLICITADA) {
            throw BusinessException.conflict("Esta incidencia ya fue resuelta.");
        }
        String nota = comentario == null || comentario.isBlank() ? null : comentario.trim();
        if (!aprobar && (nota == null || nota.length() < 5)) {
            throw BusinessException.badRequest("Para rechazar, explica el motivo.");
        }
        if (aprobar) {
            TipoIncidencia tipo = tipoRepository.findById(i.getTipoIncidenciaId()).orElseThrow();
            if (Boolean.TRUE.equals(tipo.getDescuentaVacaciones())) {
                Empleado e = empleadoRepository.findById(i.getEmpleadoId()).orElseThrow();
                validarSaldo(e, i.getDiasLaborables(), i.getIncidenciaId());
            }
        }
        IncidenciaDto antes = dtos(List.of(i)).get(0);
        i.setEstado(aprobar ? Incidencia.Estado.APROBADA : Incidencia.Estado.RECHAZADA);
        i.setResueltoPor(currentUser.requerido().usuarioId());
        i.setResueltoEn(Instant.now());
        i.setComentarioResolucion(nota);
        i = repository.saveAndFlush(i);
        IncidenciaDto dto = dtos(List.of(i)).get(0);
        bitacora.registrar(aprobar ? "APROBACION" : "RECHAZO", "incidencia", id, antes, dto);
        if (aprobar) {
            recalculo.alConfirmarPeriodo(i.getEmpleadoId(), i.getFechaInicio(), i.getFechaFin());
        }
        return dto;
    }

    /** RH cancela cualquiera vigente; un jefe solo las solicitudes que él hizo y que aún no se resuelven. */
    public IncidenciaDto cancelar(Long id, String motivo) {
        CurrentUser yo = currentUser.requerido();
        Incidencia i = incidencia(id);
        if (i.getEstado() != Incidencia.Estado.SOLICITADA && i.getEstado() != Incidencia.Estado.APROBADA) {
            throw BusinessException.conflict("Esta incidencia ya está " + i.getEstado().name().toLowerCase() + ".");
        }
        alcance.exigir(i.getEmpleadoId());
        if (!yo.puede(Permiso.INCIDENCIAS_APROBAR)
                && (i.getEstado() != Incidencia.Estado.SOLICITADA || !yo.usuarioId().equals(i.getSolicitadoPor()))) {
            throw BusinessException.unprocessable("Solo puedes cancelar solicitudes tuyas que aún no se resuelven.");
        }
        boolean estabaAprobada = i.getEstado() == Incidencia.Estado.APROBADA;
        IncidenciaDto antes = dtos(List.of(i)).get(0);
        // Una solicitud cancelada no tiene resolución; la base exige resuelto_por si no está SOLICITADA.
        if (i.getResueltoPor() == null) {
            i.setResueltoPor(yo.usuarioId());
            i.setResueltoEn(Instant.now());
        }
        i.setEstado(Incidencia.Estado.CANCELADA);
        i.setCanceladoPor(yo.usuarioId());
        i.setCanceladoEn(Instant.now());
        i.setMotivoCancelacion(motivo.trim());
        i = repository.saveAndFlush(i);
        IncidenciaDto dto = dtos(List.of(i)).get(0);
        bitacora.registrar("CANCELACION", "incidencia", id, antes, dto);
        if (estabaAprobada) {
            recalculo.alConfirmarPeriodo(i.getEmpleadoId(), i.getFechaInicio(), i.getFechaFin());
        }
        return dto;
    }

    /**
     * El empleado la pide desde su portal: queda SOLICITADA para que RH la apruebe o rechace.
     * Mismas reglas que una solicitud del panel (fechas, traslapes, saldo de vacaciones, folio).
     */
    public IncidenciaDto crearDesdePortal(Long empleadoId, Long tipoIncidenciaId, LocalDate ini, LocalDate fin,
                                          String folio, String comentario) {
        Empleado e = empleadoRepository.findById(empleadoId)
                .orElseThrow(() -> BusinessException.badRequest("El empleado no existe."));
        if (!Boolean.TRUE.equals(e.getActivo())) {
            throw BusinessException.unprocessable("Tu acceso ya no está activo.");
        }
        TipoIncidencia tipo = tipoRepository.findById(tipoIncidenciaId)
                .filter(t -> Boolean.TRUE.equals(t.getActivo()))
                .orElseThrow(() -> BusinessException.badRequest("Ese tipo de solicitud ya no está disponible."));
        if (fin.isBefore(ini)) {
            throw BusinessException.badRequest("La fecha final no puede ser anterior a la inicial.");
        }
        if (ChronoUnit.DAYS.between(ini, fin) >= 366) {
            throw BusinessException.badRequest("Una solicitud no puede durar más de un año.");
        }
        if (ini.isBefore(e.getFechaIngreso())) {
            throw BusinessException.unprocessable("Las fechas son anteriores a tu fecha de ingreso.");
        }
        String f = folio == null || folio.isBlank() ? null : folio.trim();
        if (Boolean.TRUE.equals(tipo.getRequiereFolio()) && f == null) {
            throw BusinessException.badRequest("Para " + tipo.getNombre().toLowerCase() + " escribe el folio.");
        }
        validarSinTraslape(e.getEmpleadoId(), ini, fin, 0L);
        int dias = jornadas.diasLaborables(e, ini, fin);
        if (dias == 0) {
            throw BusinessException.unprocessable("En esas fechas no tienes días de trabajo.");
        }
        if (Boolean.TRUE.equals(tipo.getDescuentaVacaciones())) {
            validarSaldo(e, dias, 0L);
        }
        String motivo = comentario == null || comentario.trim().length() < 5
                ? "Solicitado desde el portal del empleado" + (comentario == null || comentario.isBlank() ? "" : ": " + comentario.trim())
                : comentario.trim();

        Incidencia i = new Incidencia();
        i.setEmpresaId(TenantContext.require());
        i.setEmpleadoId(e.getEmpleadoId());
        i.setTipoIncidenciaId(tipo.getTipoIncidenciaId());
        i.setFechaInicio(ini);
        i.setFechaFin(fin);
        i.setDiasLaborables((short) dias);
        i.setFolio(f);
        i.setMotivo(motivo);
        i.setSolicitadoPor(null);
        i.setSolicitadoPorEmpleado(true);
        i.setEstado(Incidencia.Estado.SOLICITADA);
        i = repository.saveAndFlush(i);
        IncidenciaDto dto = dtos(List.of(i)).get(0);
        bitacora.registrar(null, "SOLICITUD_PORTAL", "incidencia", i.getIncidenciaId(), null, dto);
        return dto;
    }

    /** El empleado cancela una solicitud suya que todavía no se resuelve. */
    public IncidenciaDto cancelarDesdePortal(Long empleadoId, Long id) {
        Incidencia i = incidencia(id);
        if (!i.getEmpleadoId().equals(empleadoId)) {
            throw BusinessException.notFound("La solicitud no existe.");
        }
        if (i.getEstado() != Incidencia.Estado.SOLICITADA) {
            throw BusinessException.conflict("Esta solicitud ya fue resuelta; pídele a RH si necesitas cambiarla.");
        }
        IncidenciaDto antes = dtos(List.of(i)).get(0);
        i.setEstado(Incidencia.Estado.CANCELADA);
        i.setCanceladoPorEmpleado(true);
        i.setCanceladoEn(Instant.now());
        i.setMotivoCancelacion("Cancelada por el empleado desde su portal");
        i = repository.saveAndFlush(i);
        IncidenciaDto dto = dtos(List.of(i)).get(0);
        bitacora.registrar(null, "CANCELACION_PORTAL", "incidencia", id, antes, dto);
        return dto;
    }

    // ------------------------------------------------------------------

    private void validarSinTraslape(Long empleadoId, LocalDate ini, LocalDate fin, long excepto) {
        List<Incidencia> cruzan = repository.vigentesQueSeCruzan(empleadoId, ini, fin, excepto);
        if (!cruzan.isEmpty()) {
            Incidencia c = cruzan.get(0);
            String tipo = tipoRepository.findById(c.getTipoIncidenciaId()).map(TipoIncidencia::getNombre).orElse("Incidencia");
            throw BusinessException.conflict("Ya tiene una incidencia en esas fechas: " + tipo + " del "
                    + DIA.format(c.getFechaInicio()) + " al " + DIA.format(c.getFechaFin())
                    + " (" + c.getEstado().name().toLowerCase() + ").");
        }
    }

    private void validarSaldo(Empleado e, int dias, long excepto) {
        int disponibles = vacaciones.disponibles(e, excepto);
        if (dias > disponibles) {
            throw BusinessException.unprocessable("Solo tiene " + Math.max(disponibles, 0)
                    + " días de vacaciones disponibles y esta incidencia usa " + dias + ".");
        }
    }

    private Incidencia incidencia(Long id) {
        return repository.findById(id).orElseThrow(() -> BusinessException.notFound("La incidencia no existe."));
    }

    private List<IncidenciaDto> dtos(List<Incidencia> lista) {
        Map<Long, Empleado> empleados = empleadoRepository.findAllById(
                        lista.stream().map(Incidencia::getEmpleadoId).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(Empleado::getEmpleadoId, Function.identity()));
        Map<Long, TipoIncidencia> tipos = porId(tipoRepository.findAllById(
                lista.stream().map(Incidencia::getTipoIncidenciaId).collect(Collectors.toSet())));
        return lista.stream()
                .map(i -> dto(i, empleados.get(i.getEmpleadoId()), tipos.get(i.getTipoIncidenciaId())))
                .toList();
    }

    static Map<Long, TipoIncidencia> porId(List<TipoIncidencia> tipos) {
        return tipos.stream().collect(Collectors.toMap(TipoIncidencia::getTipoIncidenciaId, Function.identity()));
    }

    static IncidenciaDto dto(Incidencia i, Empleado e, TipoIncidencia t) {
        return new IncidenciaDto(i.getIncidenciaId(), i.getEmpleadoId(),
                e == null ? null : e.getNumeroEmpleado(), e == null ? null : e.getNombreCompleto(),
                i.getTipoIncidenciaId(), t == null ? null : t.getNombre(), t == null ? null : t.getClave(),
                t != null && Boolean.TRUE.equals(t.getConGoce()),
                i.getFechaInicio(), i.getFechaFin(), i.getDiasLaborables(), i.getFolio(), i.getMotivo(),
                i.getEstado().name(), i.getCreadoEn(), i.getResueltoEn(), i.getComentarioResolucion(),
                i.getCanceladoEn(), i.getMotivoCancelacion(), Boolean.TRUE.equals(i.getSolicitadoPorEmpleado()));
    }
}
