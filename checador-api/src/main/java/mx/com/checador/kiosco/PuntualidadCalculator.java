package mx.com.checador.kiosco;

import mx.com.checador.horario.TurnoDelDiaService;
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

    private final TurnoDelDiaService turnoDelDia;

    public Resultado calcular(Long empleadoId, TipoChecada tipo, ZonedDateTime momento) {
        return calcular(empleadoId, tipo, momento, null);
    }

    /**
     * salidaPrevia: en una ENTRADA, la salida válida inmediatamente anterior del mismo empleado (o null).
     * Con comida checada sirve para reconocer el regreso de comida.
     * COMIDA_SALIDA: minutos = duración de la comida (para decir a qué hora regresa).
     * COMIDA_REGRESO: minutos = lo que duró. COMIDA_TARDE: minutos = lo que se pasó.
     */
    public Resultado calcular(Long empleadoId, TipoChecada tipo, ZonedDateTime momento, ZonedDateTime salidaPrevia) {
        LocalDate fecha = momento.toLocalDate();
        Optional<TurnoDelDiaService.TurnoDelDia> td = turnoDelDia.resolver(empleadoId, fecha);
        if (td.isEmpty()) {
            return new Resultado("SIN_TURNO", null, null);
        }
        Turno t = td.get().turno();
        String nombre = t.getNombre() + " " + t.horario();

        if (Boolean.TRUE.equals(t.getCruzaMedianoche())) {
            return new Resultado("SIN_EVALUAR", null, nombre);
        }
        if (td.get().descanso()) {
            return new Resultado("DESCANSO", null, nombre);
        }

        LocalTime hora = momento.toLocalTime();
        // Comida checada: la salida en el rango de comida es salida a comer; la siguiente entrada, el regreso.
        if (tipo == TipoChecada.SALIDA && t.esHoraDeComida(hora)) {
            return new Resultado("COMIDA_SALIDA", (int) t.getComidaMin(), nombre);
        }
        if (tipo == TipoChecada.ENTRADA && salidaPrevia != null && salidaPrevia.toLocalDate().equals(fecha)
                && t.esHoraDeComida(salidaPrevia.toLocalTime())) {
            int duro = (int) Math.max(0, Duration.between(salidaPrevia, momento).toMinutes());
            int deMas = duro - t.getComidaMin();
            int tolerancia = t.getComidaToleranciaMin() == null ? 0 : t.getComidaToleranciaMin();
            return deMas > tolerancia
                    ? new Resultado("COMIDA_TARDE", deMas, nombre)
                    : new Resultado("COMIDA_REGRESO", duro, nombre);
        }
        // Flexible: la salida no tiene hora fija (por día, lo que le faltó se ve en su jornada); por semana
        // tampoco hay hora de entrada.
        if (t.porSemana() || (t.porDia() && tipo == TipoChecada.SALIDA)) {
            return new Resultado("SIN_EVALUAR", null, nombre);
        }
        if (t.porDia()) {
            long tarde = Duration.between(t.getEntradaHasta(), hora).toMinutes();
            return tarde > 0
                    ? new Resultado("RETARDO", (int) tarde, nombre)
                    : new Resultado("A_TIEMPO", null, nombre);
        }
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
