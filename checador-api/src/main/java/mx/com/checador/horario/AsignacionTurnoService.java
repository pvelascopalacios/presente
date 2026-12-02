package mx.com.checador.horario;

import lombok.RequiredArgsConstructor;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.empleado.Empleado;
import mx.com.checador.domain.empleado.EmpleadoRepository;
import mx.com.checador.domain.horario.EmpleadoTurno;
import mx.com.checador.domain.horario.EmpleadoTurnoRepository;
import mx.com.checador.domain.horario.Turno;
import mx.com.checador.domain.horario.TurnoRepository;
import mx.com.checador.horario.dto.AsignacionDto;
import mx.com.checador.horario.dto.AsignacionRequest;
import mx.com.checador.security.CurrentUserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Asignación de turno con vigencia. Para cambiar de turno se manda la nueva fecha de inicio:
 * la asignación abierta se cierra un día antes, en la misma transacción.
 * PostgreSQL (EXCLUDE) garantiza que nunca queden dos turnos traslapados.
 */
@Service
@Transactional
@RequiredArgsConstructor
public class AsignacionTurnoService {

    private static final ZoneId MX = ZoneId.of("America/Mexico_City");

    private final EmpleadoTurnoRepository repository;
    private final EmpleadoRepository empleadoRepository;
    private final TurnoRepository turnoRepository;
    private final CurrentUserService currentUser;
    private final BitacoraService bitacora;

    @Transactional(readOnly = true)
    public List<AsignacionDto> historial(Long empleadoId) {
        empleado(empleadoId);
        Map<Long, String> turnos = turnoRepository.findAll().stream()
                .collect(Collectors.toMap(Turno::getTurnoId, Turno::getNombre));
        LocalDate hoy = LocalDate.now(MX);
        return repository.historial(empleadoId).stream().map(a -> dto(a, turnos.get(a.getTurnoId()), hoy)).toList();
    }

    public AsignacionDto asignar(Long empleadoId, AsignacionRequest req) {
        Empleado e = empleado(empleadoId);
        if (!Boolean.TRUE.equals(e.getActivo())) {
            throw BusinessException.unprocessable("El empleado está dado de baja.");
        }
        Turno t = turnoRepository.findById(req.turnoId())
                .orElseThrow(() -> BusinessException.badRequest("El turno no existe."));
        if (!Boolean.TRUE.equals(t.getActivo())) {
            throw BusinessException.unprocessable("El turno está inactivo.");
        }
        if (req.vigenteHasta() != null && req.vigenteHasta().isBefore(req.vigenteDesde())) {
            throw BusinessException.badRequest("La fecha de término no puede ser anterior a la de inicio.");
        }
        if (req.vigenteDesde().isBefore(e.getFechaIngreso())) {
            throw BusinessException.badRequest("El turno no puede empezar antes de la fecha de ingreso del empleado.");
        }

        Optional<EmpleadoTurno> abierta = repository.abierta(empleadoId);
        if (abierta.isPresent()) {
            EmpleadoTurno a = abierta.get();
            if (!a.getVigenteDesde().isBefore(req.vigenteDesde())) {
                throw BusinessException.conflict("Ya hay un turno vigente desde el " + a.getVigenteDesde()
                        + ". La nueva asignación debe empezar después de esa fecha.");
            }
            LocalDate antesHasta = a.getVigenteHasta();
            a.setVigenteHasta(req.vigenteDesde().minusDays(1));
            repository.saveAndFlush(a); // se cierra primero para que la nueva no se traslape
            bitacora.registrar("CIERRE", "empleado_turno", a.getEmpleadoTurnoId(),
                    Map.of("vigenteHasta", String.valueOf(antesHasta)), Map.of("vigenteHasta", a.getVigenteHasta().toString()));
        }

        EmpleadoTurno nueva = new EmpleadoTurno();
        nueva.setEmpresaId(e.getEmpresaId());
        nueva.setEmpleadoId(empleadoId);
        nueva.setTurnoId(t.getTurnoId());
        nueva.setVigenteDesde(req.vigenteDesde());
        nueva.setVigenteHasta(req.vigenteHasta());
        nueva.setCreadoPor(currentUser.usuarioIdOpcional().orElse(null));
        nueva = repository.saveAndFlush(nueva);

        AsignacionDto dto = dto(nueva, t.getNombre(), LocalDate.now(MX));
        bitacora.registrar("ALTA", "empleado_turno", nueva.getEmpleadoTurnoId(), null, dto);
        return dto;
    }

    private Empleado empleado(Long id) {
        return empleadoRepository.findById(id).orElseThrow(() -> BusinessException.notFound("El empleado no existe."));
    }

    private static AsignacionDto dto(EmpleadoTurno a, String turno, LocalDate hoy) {
        boolean vigente = !a.getVigenteDesde().isAfter(hoy) && (a.getVigenteHasta() == null || !a.getVigenteHasta().isBefore(hoy));
        return new AsignacionDto(a.getEmpleadoTurnoId(), a.getEmpleadoId(), a.getTurnoId(), turno,
                a.getVigenteDesde(), a.getVigenteHasta(), vigente);
    }
}
