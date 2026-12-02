package mx.com.checador.jornada;

import mx.com.checador.domain.checada.Checada;
import mx.com.checador.domain.checada.TipoChecada;
import mx.com.checador.domain.horario.Turno;
import mx.com.checador.domain.jornada.EstadoJornada;

import java.time.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Cálculo puro de la jornada de un día (sin base de datos), para poder probarlo y usarlo en vivo.
 *
 * Reglas:
 * - Las checadas se emparejan en orden: una ENTRADA abre, la siguiente SALIDA cierra.
 *   Entradas repetidas con una ya abierta se ignoran (doble checada); salidas sin entrada también.
 * - La jornada pertenece al día de la ENTRADA, aunque la salida caiga al día siguiente (turnos nocturnos).
 * - Con varias entradas/salidas en el día, los huecos entre ellas ya son la comida (no se descuenta nada más).
 *   Con una sola, se descuenta la comida del turno si se trabajó al menos {@code comidaDesdeHoras}.
 * - Día laborable sin checadas: INCIDENCIA si una incidencia aprobada lo cubre; si no, FALTA (o PENDIENTE hoy).
 * - Día laborable: ordinarias = hasta la jornada del turno, sin pasar del máximo legal de su tipo
 *   (8 h diurna, 7 nocturna, 7.5 mixta; arts. 60 y 61 LFT); lo que pase de ahí es extra
 *   (si llega al mínimo configurado). Descanso o festivo trabajado: va aparte, no es extra ordinaria.
 */
public final class JornadaCalculator {

    /** Datos del día que necesita el cálculo. */
    public record Entrada(
            LocalDate fecha,
            ZoneId zona,
            Turno turno,                 // null = sin turno asignado
            boolean descanso,            // el turno marca ese día como descanso
            boolean festivo,
            boolean incidencia,          // hay una incidencia aprobada ese día
            List<Checada> checadas,      // válidas, ordenadas, de un rango amplio alrededor del día
            Instant ahora,
            JornadaProperties props) {
    }

    public record Resultado(
            EstadoJornada estado,
            Instant entrada,
            Instant salida,
            int checadas,
            int trabajados,
            int comida,
            int ordinarios,
            int extra,
            int descansoTrabajado,
            int retardo,
            int salidaAnticipada,
            boolean dentro) {
    }

    private record Par(Checada entrada, Checada salida) {
    }

    private JornadaCalculator() {
    }

    /** null si no hay nada que registrar (sin turno y sin checadas). */
    public static Resultado calcular(Entrada in) {
        Duration maxTurno = Duration.ofHours(in.props().horasMaxTurno());
        List<Par> pares = emparejar(in.checadas(), maxTurno).stream()
                .filter(p -> p.entrada().getTsChecada().atZone(in.zona()).toLocalDate().equals(in.fecha()))
                .toList();

        // Minutos trabajados.
        long bruto = 0;
        boolean dentro = false;
        boolean sinSalida = false;
        int completas = 0;
        for (Par p : pares) {
            Instant ent = p.entrada().getTsChecada();
            if (p.salida() != null) {
                bruto += Duration.between(ent, p.salida().getTsChecada()).toMinutes();
                completas++;
            } else if (Duration.between(ent, in.ahora()).compareTo(maxTurno) <= 0 && !in.ahora().isBefore(ent)) {
                bruto += Duration.between(ent, in.ahora()).toMinutes();
                dentro = true;
            } else {
                sinSalida = true;
            }
        }
        int comida = 0;
        int trabajados = (int) bruto;
        if (pares.size() == 1 && in.turno() != null && bruto >= in.props().comidaDesdeHoras() * 60L) {
            comida = Math.min(in.turno().getComidaMin(), trabajados);
            trabajados -= comida;
        } else if (pares.size() > 1) {
            comida = huecos(pares);
        }

        Instant primera = pares.isEmpty() ? null : pares.get(0).entrada().getTsChecada();
        Par ultimo = pares.isEmpty() ? null : pares.get(pares.size() - 1);
        Instant ultimaSalida = ultimo == null || ultimo.salida() == null ? null : ultimo.salida().getTsChecada();
        int numChecadas = pares.stream().mapToInt(p -> p.salida() == null ? 1 : 2).sum();
        LocalDate hoy = in.ahora().atZone(in.zona()).toLocalDate();

        // Sin turno.
        if (in.turno() == null) {
            if (pares.isEmpty()) {
                return null;
            }
            return new Resultado(EstadoJornada.SIN_TURNO, primera, ultimaSalida, numChecadas, trabajados, comida,
                    0, 0, 0, 0, 0, dentro);
        }

        // Descanso o festivo.
        if (in.festivo() || in.descanso()) {
            EstadoJornada estado = pares.isEmpty()
                    ? (in.festivo() ? EstadoJornada.FESTIVO : EstadoJornada.DESCANSO)
                    : (in.festivo() ? EstadoJornada.FESTIVO_TRABAJADO : EstadoJornada.DESCANSO_TRABAJADO);
            return new Resultado(estado, primera, ultimaSalida, numChecadas, trabajados, comida,
                    0, 0, trabajados, 0, 0, dentro);
        }

        // Laborable sin checadas: incidencia, falta o (hoy) pendiente.
        if (pares.isEmpty()) {
            EstadoJornada estado = in.incidencia() ? EstadoJornada.INCIDENCIA
                    : in.fecha().isBefore(hoy) ? EstadoJornada.FALTA
                    : EstadoJornada.PENDIENTE;
            return new Resultado(estado, null, null, 0, 0, 0, 0, 0, 0, 0, 0, false);
        }

        Turno t = in.turno();
        int jornada = t.minutosOrdinariosDia();
        int ordinarios = Math.min(trabajados, jornada);
        int extraBruto = Math.max(0, trabajados - jornada);
        int extra = extraBruto >= in.props().extraMinimaMin() ? extraBruto : 0;

        LocalDateTime entradaEsperada = in.fecha().atTime(t.getHoraEntrada());
        long tarde = Duration.between(entradaEsperada, LocalDateTime.ofInstant(primera, in.zona())).toMinutes();
        int retardo = tarde > t.getToleranciaMin() ? (int) tarde : 0;

        int anticipada = 0;
        if (!dentro && ultimaSalida != null) {
            LocalDateTime salidaEsperada = in.fecha().atTime(t.getHoraSalida());
            if (Boolean.TRUE.equals(t.getCruzaMedianoche()) || !t.getHoraSalida().isAfter(t.getHoraEntrada())) {
                salidaEsperada = salidaEsperada.plusDays(1);
            }
            long antes = Duration.between(LocalDateTime.ofInstant(ultimaSalida, in.zona()), salidaEsperada).toMinutes();
            anticipada = antes > 0 ? (int) antes : 0;
        }

        EstadoJornada estado = dentro ? EstadoJornada.EN_CURSO
                : sinSalida ? EstadoJornada.SIN_SALIDA
                : EstadoJornada.COMPLETA;
        return new Resultado(estado, primera, ultimaSalida, numChecadas, trabajados, comida,
                ordinarios, extra, 0, retardo, anticipada, dentro);
    }

    private static List<Par> emparejar(List<Checada> checadas, Duration maxTurno) {
        List<Par> pares = new ArrayList<>();
        Checada abierta = null;
        for (Checada c : checadas) {
            if (c.getTipo() == TipoChecada.ENTRADA) {
                if (abierta == null) {
                    abierta = c;
                } else if (Duration.between(abierta.getTsChecada(), c.getTsChecada()).compareTo(maxTurno) > 0) {
                    pares.add(new Par(abierta, null));
                    abierta = c;
                }
                // Si no, es una entrada repetida: se ignora.
            } else if (abierta != null
                    && Duration.between(abierta.getTsChecada(), c.getTsChecada()).compareTo(maxTurno) <= 0) {
                pares.add(new Par(abierta, c));
                abierta = null;
            }
            // Salida sin entrada abierta: se ignora.
        }
        if (abierta != null) {
            pares.add(new Par(abierta, null));
        }
        return pares;
    }

    private static int huecos(List<Par> pares) {
        long total = 0;
        for (int i = 1; i < pares.size(); i++) {
            Checada salidaAnterior = pares.get(i - 1).salida();
            if (salidaAnterior != null) {
                total += Math.max(0, Duration.between(salidaAnterior.getTsChecada(),
                        pares.get(i).entrada().getTsChecada()).toMinutes());
            }
        }
        return (int) total;
    }
}
