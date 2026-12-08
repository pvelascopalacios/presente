package mx.com.checador.horario;

import lombok.RequiredArgsConstructor;
import mx.com.checador.domain.horario.EmpleadoTurno;
import mx.com.checador.domain.horario.EmpleadoTurnoRepository;
import mx.com.checador.domain.horario.Turno;
import mx.com.checador.domain.horario.TurnoDia;
import mx.com.checador.domain.horario.TurnoDiaRepository;
import mx.com.checador.domain.horario.TurnoRepository;
import mx.com.checador.horario.rol.RolRotativoRepository;
import mx.com.checador.horario.rol.RolRotativoRepository.Grupo;
import mx.com.checador.horario.rol.RolRotativoRepository.Paso;
import mx.com.checador.horario.rol.RolRotativoRepository.Rol;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Qué turno le toca a un empleado en una fecha y si ese día descansa.
 * Turno fijo: el de su asignación, con los descansos de la semana del turno.
 * Rol rotativo: el paso del ciclo que le toca a su grupo ese día (por días) o esa semana (por semanas).
 * Un día de descanso del rol regresa un turno de referencia del rol con descanso = true, para que
 * la jornada se marque como DESCANSO (o DESCANSO_TRABAJADO si checó) y no como "sin turno".
 */
@Service
@RequiredArgsConstructor
public class TurnoDelDiaService {

    public record TurnoDelDia(Turno turno, boolean descanso, Long rolGrupoId, String rol, String grupo) {
    }

    private final EmpleadoTurnoRepository asignaciones;
    private final TurnoRepository turnos;
    private final TurnoDiaRepository dias;
    private final RolRotativoRepository roles;

    public Optional<TurnoDelDia> resolver(Long empleadoId, LocalDate fecha) {
        Optional<EmpleadoTurno> a = asignaciones.vigenteEn(empleadoId, fecha);
        if (a.isEmpty()) {
            return Optional.empty();
        }
        EmpleadoTurno et = a.get();
        if (et.getTurnoId() != null) {
            return turnos.findById(et.getTurnoId())
                    .map(t -> new TurnoDelDia(t, descansoSemanal(t, fecha), null, null, null));
        }
        return et.getRolGrupoId() == null ? Optional.empty() : delGrupo(et.getRolGrupoId(), fecha);
    }

    /** El turno que le toca a un grupo en una fecha (lo usa también la vista de calendario del rol). */
    public Optional<TurnoDelDia> delGrupo(Long grupoId, LocalDate fecha) {
        Optional<Grupo> g = roles.grupo(grupoId);
        if (g.isEmpty()) {
            return Optional.empty();
        }
        Optional<Rol> r = roles.rol(g.get().rolId());
        if (r.isEmpty()) {
            return Optional.empty();
        }
        List<Paso> pasos = roles.pasos(r.get().rolId());
        if (pasos.isEmpty()) {
            return Optional.empty();
        }
        Paso p = paso(r.get().tipo(), pasos, g.get().fechaInicio(), fecha);
        if (p.turnoId() == null) {
            Long referencia = pasos.stream().map(Paso::turnoId).filter(Objects::nonNull).findFirst().orElse(null);
            return referencia == null ? Optional.empty() : turnos.findById(referencia)
                    .map(t -> new TurnoDelDia(t, true, grupoId, r.get().nombre(), g.get().nombre()));
        }
        return turnos.findById(p.turnoId()).map(t -> new TurnoDelDia(t,
                "SEMANAS".equals(r.get().tipo()) && descansoSemanal(t, fecha), grupoId, r.get().nombre(), g.get().nombre()));
    }

    /** Horas máximas entre una entrada y su salida para ese día (turnos de 24 h necesitan más). */
    public long horasMaximas(Long empleadoId, LocalDate fecha, long porDefecto) {
        return resolver(empleadoId, fecha).map(t -> Turno.horasMaximas(t.turno(), porDefecto)).orElse(porDefecto);
    }

    /** Paso del ciclo para una fecha: por días cuenta días desde el inicio; por semanas, semanas (lunes a domingo). */
    public static Paso paso(String tipo, List<Paso> pasos, LocalDate inicio, LocalDate fecha) {
        long indice = "SEMANAS".equals(tipo)
                ? Math.floorDiv(ChronoUnit.DAYS.between(lunes(inicio), lunes(fecha)), 7)
                : ChronoUnit.DAYS.between(inicio, fecha);
        return pasos.get((int) Math.floorMod(indice, (long) pasos.size()));
    }

    private boolean descansoSemanal(Turno t, LocalDate fecha) {
        int dia = fecha.getDayOfWeek().getValue();
        return dias.porTurno(t.getTurnoId()).stream()
                .filter(d -> d.getDiaSemana() == dia)
                .findFirst()
                .map(TurnoDia::getEsDescanso)
                .orElse(true);
    }

    private static LocalDate lunes(LocalDate f) {
        return f.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }
}
