package mx.com.checador.checada;

import lombok.RequiredArgsConstructor;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.checada.dto.CorreccionDirectaRequest;
import mx.com.checador.checada.dto.CorreccionDto;
import mx.com.checador.checada.dto.CorreccionRequest;
import mx.com.checador.checada.dto.ResolucionRequest;
import mx.com.checador.checada.dto.ReversionRequest;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.checada.*;
import mx.com.checador.domain.empleado.Empleado;
import mx.com.checador.domain.empleado.EmpleadoRepository;
import mx.com.checador.domain.seguridad.Rol;
import mx.com.checador.domain.seguridad.Usuario;
import mx.com.checador.domain.seguridad.UsuarioRepository;
import mx.com.checador.jornada.JornadaRecalculo;
import mx.com.checador.kiosco.ZonaHorariaService;
import mx.com.checador.security.CurrentUser;
import mx.com.checador.security.CurrentUserService;
import org.springframework.jdbc.core.JdbcTemplate;
import mx.com.checador.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Correcciones: nunca se modifica una checada.
 * Alta aprobada → se inserta una checada nueva (metodo CORRECCION) que entra a la cadena.
 * Anulación aprobada → la checada original queda, marcada como anulada en consultas y cálculos.
 * Corrección directa (RH o contador) → anulación + alta ya aprobadas, ligadas por reemplaza_checada_id.
 */
@Service
@Transactional
@RequiredArgsConstructor
public class CorreccionService {

    private static final DateTimeFormatter FECHA_HORA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    /** Hasta cuántos días atrás se corrige directo (cubre el cierre de una nómina mensual). */
    static final int DIAS_CORRECCION_DIRECTA = 62;

    private final ChecadaCorreccionRepository repository;
    private final ChecadaRepository checadaRepository;
    private final EmpleadoRepository empleadoRepository;
    private final ZonaHorariaService zonas;
    private final CurrentUserService currentUser;
    private final BitacoraService bitacora;
    private final JornadaRecalculo jornadaRecalculo;
    private final UsuarioRepository usuarioRepository;
    private final JdbcTemplate jdbcTemplate;

    @Transactional(readOnly = true)
    public List<CorreccionDto> listar(ChecadaCorreccion.Estado estado) {
        String e = estado == null ? "" : estado.name();
        CurrentUser yo = currentUser.requerido();
        // El jefe de área solo ve lo que él pidió.
        return dtos(yo.rol() == Rol.JEFE_AREA ? repository.deUsuario(yo.usuarioId(), e) : repository.listar(e));
    }

    public CorreccionDto solicitar(CorreccionRequest req) {
        Empleado e = empleadoRepository.findById(req.empleadoId())
                .orElseThrow(() -> BusinessException.badRequest("El empleado no existe."));
        CurrentUser yo = currentUser.requerido();
        if (yo.rol() == Rol.JEFE_AREA && !esSuJefe(yo.usuarioId(), e.getEmpleadoId())) {
            throw BusinessException.unprocessable("Solo puedes pedir correcciones del personal a tu cargo.");
        }
        ChecadaCorreccion c = new ChecadaCorreccion();
        c.setEmpresaId(TenantContext.require());
        c.setEmpleadoId(e.getEmpleadoId());
        c.setTipo(req.tipo());
        c.setMotivo(req.motivo().trim());
        c.setSolicitadoPor(currentUser.requerido().usuarioId());

        if (req.tipo() == ChecadaCorreccion.Tipo.ALTA) {
            if (req.tipoChecada() == null || req.fechaHora() == null) {
                throw BusinessException.badRequest("Para un alta indica si es entrada o salida y la fecha y hora.");
            }
            Instant ts = req.fechaHora().atZone(zonas.deSucursal(e.getSucursalId())).toInstant();
            if (ts.isAfter(Instant.now())) {
                throw BusinessException.badRequest("No se puede registrar una checada en el futuro.");
            }
            if (ts.isBefore(Instant.now().minus(Duration.ofDays(30)))) {
                throw BusinessException.unprocessable("Solo se pueden dar de alta checadas de los últimos 30 días.");
            }
            c.setTipoChecada(req.tipoChecada());
            c.setTsPropuesto(ts);
            if (req.reemplazaChecadaId() != null) {
                Checada original = checadaRepository.findById(req.reemplazaChecadaId())
                        .orElseThrow(() -> BusinessException.badRequest("La checada no existe."));
                if (!original.getEmpleadoId().equals(e.getEmpleadoId())) {
                    throw BusinessException.badRequest("La checada no es de ese empleado.");
                }
                if (repository.anulacionActiva(original.getChecadaId()) || repository.reemplazoActivo(original.getChecadaId())) {
                    throw BusinessException.conflict("Esa checada ya está anulada o tiene un cambio pendiente.");
                }
                if (original.getTipo() == req.tipoChecada() && ts.equals(original.getTsChecada())) {
                    throw BusinessException.badRequest("La hora nueva es igual a la que ya tiene la checada.");
                }
                c.setReemplazaChecadaId(original.getChecadaId());
            }
        } else {
            if (req.checadaId() == null) {
                throw BusinessException.badRequest("Indica qué checada se anula.");
            }
            Checada ch = checadaRepository.findById(req.checadaId())
                    .orElseThrow(() -> BusinessException.badRequest("La checada no existe."));
            if (!ch.getEmpleadoId().equals(e.getEmpleadoId())) {
                throw BusinessException.badRequest("La checada no es de ese empleado.");
            }
            if (repository.anulacionActiva(ch.getChecadaId()) || repository.reemplazoActivo(ch.getChecadaId())) {
                throw BusinessException.conflict("Esa checada ya tiene una anulación o un cambio solicitado o aprobado.");
            }
            c.setChecadaId(ch.getChecadaId());
        }
        c = repository.saveAndFlush(c);
        CorreccionDto dto = dtos(List.of(c)).get(0);
        bitacora.registrar("SOLICITUD", "checada_correccion", c.getChecadaCorreccionId(), null, dto);
        return dto;
    }

    public CorreccionDto resolver(Long id, ResolucionRequest req) {
        ChecadaCorreccion c = repository.findById(id)
                .orElseThrow(() -> BusinessException.notFound("La corrección no existe."));
        if (c.getEstado() != ChecadaCorreccion.Estado.SOLICITADA) {
            throw BusinessException.conflict("Esta corrección ya fue resuelta.");
        }
        String comentario = req.comentario() == null ? null : req.comentario().trim();
        if (!req.aprobar() && (comentario == null || comentario.length() < 5)) {
            throw BusinessException.badRequest("Para rechazar, explica el motivo.");
        }
        Long usuarioId = currentUser.requerido().usuarioId();

        if (req.aprobar() && c.getTipo() == ChecadaCorreccion.Tipo.ALTA) {
            if (c.getTsPropuesto().isBefore(Instant.now().minus(Duration.ofDays(30)))) {
                throw BusinessException.unprocessable("La checada propuesta ya tiene más de 30 días; recházala y registra una nueva.");
            }
            Empleado e = empleadoRepository.findById(c.getEmpleadoId())
                    .orElseThrow(() -> BusinessException.notFound("El empleado no existe."));
            Checada original = null;
            if (c.getReemplazaChecadaId() != null) {
                original = checadaRepository.findById(c.getReemplazaChecadaId()).orElseThrow();
                if (repository.anulacionActiva(original.getChecadaId())) {
                    throw BusinessException.conflict("La checada original ya fue anulada; rechaza esta solicitud.");
                }
            }
            // Primero se resuelve la corrección (la checada la referencia) y después se inserta la checada.
            marcar(c, ChecadaCorreccion.Estado.APROBADA, usuarioId, comentario);
            insertarChecada(c, e);
            if (original != null) {
                anular(original, c.getMotivo(), usuarioId);
                if (!mismoDia(original.getTsChecada(), c.getTsPropuesto())) {
                    jornadaRecalculo.alConfirmar(c.getEmpleadoId(), original.getTsChecada());
                }
            }
        } else {
            marcar(c, req.aprobar() ? ChecadaCorreccion.Estado.APROBADA : ChecadaCorreccion.Estado.RECHAZADA,
                    usuarioId, comentario);
        }
        if (req.aprobar()) {
            Instant momento = c.getTipo() == ChecadaCorreccion.Tipo.ALTA
                    ? c.getTsPropuesto()
                    : checadaRepository.findById(c.getChecadaId()).map(Checada::getTsChecada).orElse(null);
            if (momento != null) {
                jornadaRecalculo.alConfirmar(c.getEmpleadoId(), momento);
            }
        }
        CorreccionDto dto = dtos(List.of(c)).get(0);
        bitacora.registrar(req.aprobar() ? "APROBACION" : "RECHAZO", "checada_correccion", id, null, dto);
        return dto;
    }

    /**
     * Corrección directa: queda aplicada sin pasar por aprobación. La checada original nunca se toca:
     * se anula (anulación aprobada) y se da de alta la nueva (alta aprobada que apunta a la original).
     */
    public CorreccionDto corregirDirecto(CorreccionDirectaRequest req) {
        Empleado e = empleadoRepository.findById(req.empleadoId())
                .orElseThrow(() -> BusinessException.badRequest("El empleado no existe."));
        Long usuarioId = currentUser.requerido().usuarioId();
        String motivo = req.motivo().trim();
        Instant ts = req.fechaHora().atZone(zonas.deSucursal(e.getSucursalId())).toInstant();
        validarMomento(ts);

        Checada original = null;
        TipoChecada tipo = req.tipoChecada();
        if (req.checadaId() != null) {
            original = checadaRepository.findById(req.checadaId())
                    .orElseThrow(() -> BusinessException.badRequest("La checada no existe."));
            if (!original.getEmpleadoId().equals(e.getEmpleadoId())) {
                throw BusinessException.badRequest("La checada no es de ese empleado.");
            }
            if (repository.anulacionActiva(original.getChecadaId())) {
                throw BusinessException.conflict("Esa checada ya está anulada o tiene una anulación pendiente.");
            }
            if (tipo == null) {
                tipo = original.getTipo();
            }
            if (tipo == original.getTipo() && ts.equals(original.getTsChecada())) {
                throw BusinessException.badRequest("La hora nueva es igual a la que ya tiene la checada.");
            }
            anular(original, motivo, usuarioId);
        } else if (tipo == null) {
            throw BusinessException.badRequest("Indica si la checada que falta es entrada o salida.");
        }

        ChecadaCorreccion alta = alta(e, tipo, ts, motivo, original == null ? null : original.getChecadaId(), usuarioId);
        jornadaRecalculo.alConfirmar(e.getEmpleadoId(), ts);
        if (original != null && !mismoDia(original.getTsChecada(), ts)) {
            jornadaRecalculo.alConfirmar(e.getEmpleadoId(), original.getTsChecada());
        }
        CorreccionDto dto = dtos(List.of(alta)).get(0);
        bitacora.registrar(original == null ? "CORRECCION_DIRECTA_ALTA" : "CORRECCION_DIRECTA_HORA",
                "checada_correccion", alta.getChecadaCorreccionId(), null, dto);
        return dto;
    }

    /**
     * Revierte una checada que salió de una corrección (solo RH). Tampoco borra nada: anula la checada
     * de la corrección y, si había reemplazado a otra, vuelve a dar de alta la hora original.
     */
    public CorreccionDto revertir(Long checadaId, ReversionRequest req) {
        Checada generada = checadaRepository.findById(checadaId)
                .orElseThrow(() -> BusinessException.notFound("La checada no existe."));
        if (generada.getCorreccionId() == null) {
            throw BusinessException.unprocessable("Solo se revierten checadas que salieron de una corrección.");
        }
        if (repository.anulacionActiva(generada.getChecadaId())) {
            throw BusinessException.conflict("Esa checada ya fue anulada o revertida.");
        }
        ChecadaCorreccion origen = repository.findById(generada.getCorreccionId()).orElseThrow();
        Empleado e = empleadoRepository.findById(generada.getEmpleadoId()).orElseThrow();
        Long usuarioId = currentUser.requerido().usuarioId();
        String motivo = "Reversión: " + req.motivo().trim();

        anular(generada, motivo, usuarioId);
        ChecadaCorreccion resultado = null;
        Instant otroMomento = null;
        if (origen.getReemplazaChecadaId() != null) {
            Checada original = checadaRepository.findById(origen.getReemplazaChecadaId()).orElseThrow();
            resultado = alta(e, original.getTipo(), original.getTsChecada(), motivo, generada.getChecadaId(), usuarioId);
            otroMomento = original.getTsChecada();
        }
        jornadaRecalculo.alConfirmar(e.getEmpleadoId(), generada.getTsChecada());
        if (otroMomento != null && !mismoDia(otroMomento, generada.getTsChecada())) {
            jornadaRecalculo.alConfirmar(e.getEmpleadoId(), otroMomento);
        }
        CorreccionDto dto = dtos(List.of(resultado != null ? resultado : origen)).get(0);
        bitacora.registrar("CORRECCION_REVERTIDA", "checada", checadaId, null, dto);
        return dto;
    }

    /** Mismo criterio que incidencias: jefe directo del empleado o jefe de su área. */
    private boolean esSuJefe(Long usuarioId, Long empleadoId) {
        Boolean r = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1
                    FROM usuario u
                    JOIN empleado e ON e.empleado_id = ?
                    LEFT JOIN area a ON a.area_id = e.area_id
                    WHERE u.usuario_id = ? AND u.empleado_id IS NOT NULL
                      AND (e.jefe_id = u.empleado_id OR a.jefe_empleado_id = u.empleado_id))
                """, Boolean.class, empleadoId, usuarioId);
        return Boolean.TRUE.equals(r);
    }

    private void validarMomento(Instant ts) {
        if (ts.isAfter(Instant.now())) {
            throw BusinessException.badRequest("No se puede registrar una checada en el futuro.");
        }
        if (ts.isBefore(Instant.now().minus(Duration.ofDays(DIAS_CORRECCION_DIRECTA)))) {
            throw BusinessException.unprocessable("Solo se corrigen checadas de los últimos " + DIAS_CORRECCION_DIRECTA + " días.");
        }
    }

    private boolean mismoDia(Instant a, Instant b) {
        ZoneId zona = zonas.deEmpresa(TenantContext.require());
        return a.atZone(zona).toLocalDate().equals(b.atZone(zona).toLocalDate());
    }

    /** Anulación ya aprobada por quien la hace. */
    private void anular(Checada ch, String motivo, Long usuarioId) {
        ChecadaCorreccion a = new ChecadaCorreccion();
        a.setEmpresaId(ch.getEmpresaId());
        a.setEmpleadoId(ch.getEmpleadoId());
        a.setTipo(ChecadaCorreccion.Tipo.ANULACION);
        a.setChecadaId(ch.getChecadaId());
        a.setMotivo(motivo);
        a.setSolicitadoPor(usuarioId);
        a.setEstado(ChecadaCorreccion.Estado.APROBADA);
        a.setResueltoPor(usuarioId);
        a.setResueltoEn(Instant.now());
        a.setComentarioResolucion("Anulada por cambio de hora");
        repository.saveAndFlush(a);
    }

    /** Alta ya aprobada + la checada nueva (método CORRECCION). */
    private ChecadaCorreccion alta(Empleado e, TipoChecada tipo, Instant ts, String motivo, Long reemplaza, Long usuarioId) {
        ChecadaCorreccion c = new ChecadaCorreccion();
        c.setEmpresaId(e.getEmpresaId());
        c.setEmpleadoId(e.getEmpleadoId());
        c.setTipo(ChecadaCorreccion.Tipo.ALTA);
        c.setTipoChecada(tipo);
        c.setTsPropuesto(ts);
        c.setMotivo(motivo);
        c.setSolicitadoPor(usuarioId);
        c.setReemplazaChecadaId(reemplaza);
        c.setEstado(ChecadaCorreccion.Estado.APROBADA);
        c.setResueltoPor(usuarioId);
        c.setResueltoEn(Instant.now());
        c.setComentarioResolucion("Corrección directa");
        c = repository.saveAndFlush(c);
        insertarChecada(c, e);
        return c;
    }

    private void insertarChecada(ChecadaCorreccion c, Empleado e) {
        Checada nueva = new Checada();
        nueva.setEmpresaId(c.getEmpresaId());
        nueva.setEmpleadoId(c.getEmpleadoId());
        nueva.setSucursalId(e.getSucursalId());
        nueva.setTipo(c.getTipoChecada());
        nueva.setMetodo(MetodoRegistro.CORRECCION);
        nueva.setTsChecada(c.getTsPropuesto());
        nueva.setSinConexion(false);
        nueva.setRequiereRevision(false);
        nueva.setOfflineUuid(UUID.randomUUID());
        nueva.setCorreccionId(c.getChecadaCorreccionId());
        checadaRepository.saveAndFlush(nueva);
    }

    private void marcar(ChecadaCorreccion c, ChecadaCorreccion.Estado estado, Long usuarioId, String comentario) {
        c.setEstado(estado);
        c.setResueltoPor(usuarioId);
        c.setResueltoEn(Instant.now());
        c.setComentarioResolucion(comentario);
        repository.saveAndFlush(c);
    }

    private List<CorreccionDto> dtos(List<ChecadaCorreccion> lista) {
        if (lista.isEmpty()) {
            return List.of();
        }
        ZoneId zona = zonas.deEmpresa(TenantContext.require());
        Map<Long, String> empleados = empleadoRepository.findAllById(
                        lista.stream().map(ChecadaCorreccion::getEmpleadoId).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(Empleado::getEmpleadoId, Empleado::getNombreCompleto));
        Set<Long> idsChecada = new HashSet<>();
        lista.forEach(c -> {
            if (c.getChecadaId() != null) {
                idsChecada.add(c.getChecadaId());
            }
            if (c.getReemplazaChecadaId() != null) {
                idsChecada.add(c.getReemplazaChecadaId());
            }
        });
        Map<Long, String> folios = idsChecada.isEmpty() ? Map.of() : checadaRepository.findAllById(idsChecada).stream()
                .collect(Collectors.toMap(Checada::getChecadaId, Checada::getFolio));
        List<Long> idsCorreccion = lista.stream().map(ChecadaCorreccion::getChecadaCorreccionId).toList();
        Map<Long, String> generados = checadaRepository.deCorrecciones(idsCorreccion).stream()
                .collect(Collectors.toMap(Checada::getCorreccionId, Checada::getFolio, (a, b) -> a));

        Map<Long, String> usuarios = usuarioRepository.findAllById(
                        lista.stream().map(ChecadaCorreccion::getSolicitadoPor).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(Usuario::getUsuarioId,
                        u -> u.getNombreMostrado() != null ? u.getNombreMostrado() : u.getCorreo()));

        return lista.stream().map(c -> new CorreccionDto(
                c.getChecadaCorreccionId(), c.getEmpleadoId(), empleados.get(c.getEmpleadoId()), c.getTipo(),
                c.getChecadaId(), c.getChecadaId() == null ? null : folios.get(c.getChecadaId()),
                c.getTipoChecada(), c.getTsPropuesto(),
                c.getTsPropuesto() == null ? null : FECHA_HORA.format(c.getTsPropuesto().atZone(zona)),
                c.getMotivo(), c.getEstado(), c.getCreadoEn(), c.getResueltoEn(), c.getComentarioResolucion(),
                generados.get(c.getChecadaCorreccionId()),
                usuarios.get(c.getSolicitadoPor()),
                c.getReemplazaChecadaId() == null ? null : folios.get(c.getReemplazaChecadaId()))).toList();
    }
}
