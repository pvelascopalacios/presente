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
 * - Con varias entradas/salidas en el día, los huecos entre ellas ya son la comida. Si no llegan a la comida
 *   del turno (comida fija), se descuenta lo que falta: una checada repetida no se vuelve tiempo extra.
 *   Con una sola, se descuenta la comida del turno si se trabajó al menos {@code comidaDesdeHoras}.
 * - Turno con comida checada: el primer hueco que empieza con una salida en el rango de comida es LA comida;
 *   si pasa de la comida del turno más su tolerancia, se anota el exceso. Si solo checó entrada y salida, se
 *   descuenta fija y se marca "no checó comida". Hoy, mientras está comiendo (salió en el rango y aún no
 *   llega la hora de salida del turno), la jornada sigue en curso: esa salida todavía no es salida anticipada.
 * - Día laborable sin checadas: INCIDENCIA si una incidencia aprobada lo cubre; si no, FALTA (o PENDIENTE hoy).
 * - Día laborable: ordinarias = hasta la jornada del turno, sin pasar del máximo legal de su tipo
 *   (8 h diurna, 7 nocturna, 7.5 mixta; arts. 60 y 61 LFT); lo que pase de ahí es extra
 *   (si llega al mínimo configurado). Descanso o festivo trabajado: va aparte, no es extra ordinaria.
 * - Turno flexible por día: retardo solo si entra después del fin del rango de entrada; salida anticipada =
 *   lo que le faltó para completar las horas del día; la extra cuenta al pasar esas horas.
 * - Turno flexible por semana: sin retardos ni salida anticipada. Ordinarias hasta completar la meta de la semana
 *   (contando lo trabajado de lunes al día anterior); lo que pase se anota como extra en el día en que ocurrió.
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
            JornadaProperties props,
            int minutosPreviosSemana) { // turno por semana: minutos trabajados de lunes al día anterior

        public Entrada(LocalDate fecha, ZoneId zona, Turno turno, boolean descanso, boolean festivo,
                       boolean incidencia, List<Checada> checadas, Instant ahora, JornadaProperties props) {
            this(fecha, zona, turno, descanso, festivo, incidencia, checadas, ahora, props, 0);
        }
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
            boolean dentro,
            Instant comidaInicio,        // comida checada: salida a comer
            Instant comidaFin,           // y regreso (null mientras come)
            int comidaExceso,            // minutos de más sobre la comida del turno (0 si dentro de la tolerancia)
            boolean comidaNoChecada,     // turno con comida checada, pero solo checó entrada y salida
            boolean comiendo) {          // ahora mismo está en su comida

        Resultado(EstadoJornada estado, Instant entrada, Instant salida, int checadas, int trabajados, int comida,
                  int ordinarios, int extra, int descansoTrabajado, int retardo, int salidaAnticipada, boolean dentro) {
            this(estado, entrada, salida, checadas, trabajados, comida, ordinarios, extra, descansoTrabajado, retardo,
                    salidaAnticipada, dentro, null, null, 0, false, false);
        }
    }

    /** Lo que se sabe de la comida checada del día. */
    private record Comida(Instant inicio, Instant fin, int exceso, boolean noChecada, boolean comiendo) {
        static final Comida NADA = new Comida(null, null, 0, false, false);
    }

    private record Par(Checada entrada, Checada salida) {
    }

    private JornadaCalculator() {
    }

    /** null si no hay nada que registrar (sin turno y sin checadas). */
    public static Resultado calcular(Entrada in) {
        Duration maxTurno = Duration.ofHours(Turno.horasMaximas(in.turno(), in.props().horasMaxTurno()));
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
        LocalDate hoyZona = in.ahora().atZone(in.zona()).toLocalDate();
        Turno tc = in.turno();
        boolean conComidaChecada = tc != null && tc.comidaChecada() && !in.descanso() && !in.festivo();
        // Hoy, salió en el rango de comida y aún no es su hora de salida: está comiendo.
        Par ultimoPar = pares.isEmpty() ? null : pares.get(pares.size() - 1);
        boolean comiendo = conComidaChecada && !dentro && ultimoPar != null && ultimoPar.salida() != null
                && in.fecha().equals(hoyZona)
                && tc.esHoraDeComida(LocalTime.ofInstant(ultimoPar.salida().getTsChecada(), in.zona()))
                && LocalDateTime.ofInstant(in.ahora(), in.zona()).isBefore(in.fecha().atTime(tc.getHoraSalida()));

        int comida = 0;
        int trabajados = (int) bruto;
        Comida infoComida = Comida.NADA;
        if (pares.size() == 1 && in.turno() != null && !comiendo && bruto >= in.props().comidaDesdeHoras() * 60L) {
            comida = Math.min(in.turno().getComidaMin(), trabajados);
            trabajados -= comida;
            // Solo checó entrada y salida: no checó comida. Si esa salida fue a la hora de comida (salió a comer
            // y ya no regresó), no se marca: sí checó su salida a comer.
            Checada unica = pares.get(0).salida();
            if (conComidaChecada && !dentro && unica != null
                    && !tc.esHoraDeComida(LocalTime.ofInstant(unica.getTsChecada(), in.zona()))) {
                infoComida = new Comida(null, null, 0, true, false);
            }
        } else if (pares.size() > 1) {
            comida = huecos(pares);
            if (conComidaChecada) {
                infoComida = comidaChecada(pares, tc, in.zona());
            } else if (in.turno() != null && bruto >= in.props().comidaDesdeHoras() * 60L
                    && comida < in.turno().getComidaMin()) {
                // Checó de más (p. ej. "¿ya checé?" y volvió a pasar) y los huecos no completan la comida del
                // turno: se descuenta lo que falta, igual que con una sola entrada y salida. Así una checada
                // repetida no se convierte en horas extra.
                int falta = Math.min(in.turno().getComidaMin() - comida, trabajados);
                trabajados -= falta;
                comida += falta;
            }
        }
        if (comiendo) {
            Instant inicio = infoComida.inicio() != null && infoComida.fin() == null ? infoComida.inicio()
                    : ultimoPar.salida().getTsChecada();
            infoComida = new Comida(inicio, null, 0, false, true);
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
        int ordinarios;
        int extraBruto;
        if (t.porSemana()) {
            int restante = Math.max(0, t.getMinutosSemana() - in.minutosPreviosSemana());
            ordinarios = Math.min(trabajados, restante);
            extraBruto = trabajados - ordinarios;
        } else {
            int jornada = t.minutosOrdinariosDia();
            ordinarios = Math.min(trabajados, jornada);
            extraBruto = Math.max(0, trabajados - jornada);
        }
        int extra = extraBruto >= in.props().extraMinimaMin() ? extraBruto : 0;

        int retardo = 0;
        if (t.porDia()) {
            long tarde = Duration.between(in.fecha().atTime(t.getEntradaHasta()), LocalDateTime.ofInstant(primera, in.zona()))
                    .toMinutes();
            retardo = tarde > 0 ? (int) tarde : 0;
        } else if (!t.porSemana()) {
            LocalDateTime entradaEsperada = in.fecha().atTime(t.getHoraEntrada());
            long tarde = Duration.between(entradaEsperada, LocalDateTime.ofInstant(primera, in.zona())).toMinutes();
            retardo = tarde > t.getToleranciaMin() ? (int) tarde : 0;
        }

        int anticipada = 0;
        if (!dentro && ultimaSalida != null && t.porDia()) {
            // Se fue sin completar sus horas del día.
            anticipada = Math.max(0, t.minutosOrdinariosDia() - trabajados);
        } else if (!dentro && ultimaSalida != null && !t.flexible()) {
            LocalDateTime salidaEsperada = in.fecha().atTime(t.getHoraSalida());
            if (Boolean.TRUE.equals(t.getCruzaMedianoche()) || !t.getHoraSalida().isAfter(t.getHoraEntrada())) {
                salidaEsperada = salidaEsperada.plusDays(1);
            }
            long antes = Duration.between(LocalDateTime.ofInstant(ultimaSalida, in.zona()), salidaEsperada).toMinutes();
            anticipada = antes > 0 ? (int) antes : 0;
        }

        if (comiendo) {
            anticipada = 0;
        }
        EstadoJornada estado = dentro || comiendo ? EstadoJornada.EN_CURSO
                : sinSalida ? EstadoJornada.SIN_SALIDA
                : EstadoJornada.COMPLETA;
        return new Resultado(estado, primera, comiendo ? null : ultimaSalida, numChecadas, trabajados, comida,
                ordinarios, extra, 0, retardo, anticipada, dentro, infoComida.inicio(), infoComida.fin(),
                infoComida.exceso(), infoComida.noChecada(), infoComida.comiendo());
    }

    /** El primer hueco que empieza con una salida en el rango de comida del turno; el exceso pasa la tolerancia. */
    private static Comida comidaChecada(List<Par> pares, Turno t, ZoneId zona) {
        for (int i = 1; i < pares.size(); i++) {
            Checada salida = pares.get(i - 1).salida();
            if (salida != null && t.esHoraDeComida(LocalTime.ofInstant(salida.getTsChecada(), zona))) {
                Instant ini = salida.getTsChecada();
                Instant fin = pares.get(i).entrada().getTsChecada();
                int duracion = (int) Math.max(0, Duration.between(ini, fin).toMinutes());
                int deMas = duracion - t.getComidaMin();
                int tolerancia = t.getComidaToleranciaMin() == null ? 0 : t.getComidaToleranciaMin();
                return new Comida(ini, fin, deMas > tolerancia ? deMas : 0, false, false);
            }
        }
        return Comida.NADA;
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
