package mx.com.checador.kiosco;

import mx.com.checador.domain.checada.TipoChecada;
import mx.com.checador.domain.horario.Turno;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.function.Predicate;

/**
 * Entrada o salida "inteligente" para turnos fijos.
 *
 * <p>Primero manda la alternancia de siempre (si la última fue una entrada reciente, ahora toca salida).
 * Cuando la alternancia diría ENTRADA pero la persona checa ya cerca o después de su hora de salida,
 * casi siempre es una salida: olvidó checar la entrada, o checó dos veces y la alternancia quedó al revés.
 * En ese caso se registra como SALIDA y se marca para que RH la revise.
 *
 * <p>No aplica a turnos flexibles, nocturnos, de 24 h, días de descanso ni empleados sin turno:
 * ahí sigue la alternancia simple.
 */
public final class DecisionTipo {

    /** Textos que se guardan en el motivo de revisión; también sirven para reconocer la checada después. */
    public static final String MOTIVO_SIN_ENTRADA = "Salida sin entrada previa";
    public static final String MOTIVO_REPETIDA = "Salida repetida (ya había checado salida)";

    /** Puntualidad que se manda a la app para cada caso. */
    public static final String SALIDA_SIN_ENTRADA = "SALIDA_SIN_ENTRADA";
    public static final String SALIDA_REPETIDA = "SALIDA_REPETIDA";

    /** Minutos antes de la hora de salida desde los que una checada ya cuenta como salida. */
    static final int VENTANA_MAX_MIN = 60;

    public enum Aviso { NINGUNO, SALIDA_SIN_ENTRADA, SALIDA_REPETIDA }

    public record Decision(TipoChecada tipo, Aviso aviso) {
        public String motivo() {
            return switch (aviso) {
                case SALIDA_SIN_ENTRADA -> MOTIVO_SIN_ENTRADA;
                case SALIDA_REPETIDA -> MOTIVO_REPETIDA;
                case NINGUNO -> null;
            };
        }
    }

    /** Lo único que se necesita del turno: horario fijo del día y cómo reconocer la hora de comida. */
    public record HorarioFijo(LocalTime entrada, LocalTime salida, Predicate<LocalTime> esHoraDeComida) {
    }

    private DecisionTipo() {
    }

    /** null si el turno no es fijo de día (o es descanso): entonces solo cuenta la alternancia. */
    public static HorarioFijo horarioFijo(Turno t, boolean descanso) {
        if (t == null || descanso || t.flexible() || Boolean.TRUE.equals(t.getCruzaMedianoche()) || t.es24Horas()
                || t.getHoraEntrada() == null || t.getHoraSalida() == null
                || !t.getHoraSalida().isAfter(t.getHoraEntrada())) {
            return null;
        }
        return new HorarioFijo(t.getHoraEntrada(), t.getHoraSalida(), t::esHoraDeComida);
    }

    /**
     * @param porAlternancia lo que diría la regla de siempre
     * @param h              horario fijo del día, o null
     * @param momento        hora local de esta checada
     * @param ultimaTipo     tipo de la última checada válida (o null)
     * @param ultimaMomento  hora local de la última checada válida (o null)
     */
    public static Decision decidir(TipoChecada porAlternancia, HorarioFijo h, LocalDateTime momento,
                                   TipoChecada ultimaTipo, LocalDateTime ultimaMomento) {
        if (porAlternancia == TipoChecada.SALIDA || h == null) {
            return new Decision(porAlternancia, Aviso.NINGUNO);
        }
        long duracion = Duration.between(h.entrada(), h.salida()).toMinutes();
        long ventana = Math.min(VENTANA_MAX_MIN, duracion / 3);
        LocalTime desde = h.salida().minusMinutes(ventana);
        if (momento.toLocalTime().isBefore(desde)) {
            return new Decision(TipoChecada.ENTRADA, Aviso.NINGUNO);
        }
        boolean salioHoy = ultimaTipo == TipoChecada.SALIDA && ultimaMomento != null
                && ultimaMomento.toLocalDate().equals(momento.toLocalDate());
        // Con comida checada: si su última salida fue a comer, esto es el regreso de comida.
        if (salioHoy && h.esHoraDeComida() != null && h.esHoraDeComida().test(ultimaMomento.toLocalTime())) {
            return new Decision(TipoChecada.ENTRADA, Aviso.NINGUNO);
        }
        return new Decision(TipoChecada.SALIDA, salioHoy ? Aviso.SALIDA_REPETIDA : Aviso.SALIDA_SIN_ENTRADA);
    }

    /** Para volver a armar la respuesta de una checada ya guardada (reenvíos y doble toque). */
    public static String puntualidadGuardada(TipoChecada tipo, String motivoRevision) {
        if (tipo != TipoChecada.SALIDA || motivoRevision == null) {
            return null;
        }
        if (motivoRevision.contains(MOTIVO_SIN_ENTRADA)) {
            return SALIDA_SIN_ENTRADA;
        }
        if (motivoRevision.contains(MOTIVO_REPETIDA)) {
            return SALIDA_REPETIDA;
        }
        return null;
    }
}
