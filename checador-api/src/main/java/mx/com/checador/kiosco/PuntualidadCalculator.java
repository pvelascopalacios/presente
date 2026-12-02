package mx.com.checador.kiosco;

import lombok.RequiredArgsConstructor;
import mx.com.checador.domain.checada.TipoChecada;
import mx.com.checador.domain.horario.*;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.Optional;

/**
 * Cálculo rápido para mostrar en la tablet (a tiempo / retardo / salida anticipada).
 * El cálculo oficial de jornada lo hará el motor de la fase 4.
 */
@Component
@RequiredArgsConstructor
public class PuntualidadCalculator {

    public record Resultado(String puntualidad, Integer minutos, String turno) {
    }

    private final EmpleadoTurnoRepository asignaciones;
    private final TurnoRepository turnos;
    private final TurnoDiaRepository dias;

    public Resultado calcular(Long empleadoId, TipoChecada tipo, ZonedDateTime momento) {
        LocalDate fecha = momento.toLocalDate();
        Optional<Turno> turnoOpt = asignaciones.vigenteEn(empleadoId, fecha)
                .flatMap(a -> turnos.findById(a.getTurnoId()));
        if (turnoOpt.isEmpty()) {
            return new Resultado("SIN_TURNO", null, null);
        }
        Turno t = turnoOpt.get();
        String nombre = t.getNombre() + " " + t.getHoraEntrada() + "–" + t.getHoraSalida();

        if (Boolean.TRUE.equals(t.getCruzaMedianoche())) {
            return new Resultado("SIN_EVALUAR", null, nombre);
        }
        short dia = (short) fecha.getDayOfWeek().getValue();
        boolean descanso = dias.porTurno(t.getTurnoId()).stream()
                .filter(d -> d.getDiaSemana() == dia)
                .findFirst()
                .map(TurnoDia::getEsDescanso)
                .orElse(true);
        if (descanso) {
            return new Resultado("DESCANSO", null, nombre);
        }

        LocalTime hora = momento.toLocalTime();
        if (tipo == TipoChecada.ENTRADA) {
            long tarde = Duration.between(t.getHoraEntrada(), hora).toMinutes();
            return tarde > t.getToleranciaMin()
                    ? new Resultado("RETARDO", (int) tarde, nombre)
                    : new Resultado("A_TIEMPO", null, nombre);
        }
        long antes = Duration.between(hora, t.getHoraSalida()).toMinutes();
        return antes > 0
                ? new Resultado("SALIDA_ANTICIPADA", (int) antes, nombre)
                : new Resultado("A_TIEMPO", null, nombre);
    }
}
