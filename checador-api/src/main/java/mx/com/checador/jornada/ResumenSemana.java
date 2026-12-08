package mx.com.checador.jornada;

import mx.com.checador.domain.jornada.EstadoJornada;
import mx.com.checador.domain.jornada.JornadaDia;
import mx.com.checador.domain.lft.LftParametro;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Set;

/** Sumas de una semana (lunes a domingo) y su reparto contra los límites de la LFT. */
record ResumenSemana(
        LocalDate lunes,
        List<JornadaDia> dias,
        LftParametro lft,
        int diasTrabajados,
        int faltas,
        int retardos,
        int diasConExtra,
        int trabajados,
        int ordinarios,
        int extra,
        int extraDobles,
        int extraTriples,
        int extraFueraDeLey,
        int descansoTrabajado,
        // Lo que va a nómina (con aprobación de extra, solo lo aprobado; sin ella, igual que extra).
        // Al aprobar parte, primero se llena lo que va al doble y luego lo del triple.
        int pagable,
        int pagableDobles,
        int pagableTriples,
        int porAprobar,
        int noAutorizada) {

    private static final Set<EstadoJornada> TRABAJADOS = Set.of(EstadoJornada.COMPLETA, EstadoJornada.EN_CURSO,
            EstadoJornada.SIN_SALIDA, EstadoJornada.DESCANSO_TRABAJADO, EstadoJornada.FESTIVO_TRABAJADO,
            EstadoJornada.SIN_TURNO);

    static LocalDate lunesDe(LocalDate fecha) {
        return fecha.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    static ResumenSemana de(LocalDate lunes, List<JornadaDia> dias, LftParametro lft) {
        int trabajadosDias = 0, faltas = 0, retardos = 0, diasExtra = 0, trab = 0, ord = 0, extra = 0, desc = 0;
        int pagable = 0, porAprobar = 0, noAutorizada = 0;
        for (JornadaDia d : dias) {
            if (TRABAJADOS.contains(d.getEstado())) {
                trabajadosDias++;
            }
            if (d.getEstado() == EstadoJornada.FALTA) {
                faltas++;
            }
            if (d.getMinutosRetardo() > 0) {
                retardos++;
            }
            if (d.getMinutosExtra() > 0) {
                diasExtra++;
            }
            trab += d.getMinutosTrabajados();
            ord += d.getMinutosOrdinarios();
            extra += d.getMinutosExtra();
            desc += d.getMinutosDescansoTrabajado();
            pagable += d.extraPagable();
            porAprobar += d.extraPorAprobar();
            noAutorizada += d.extraNoAutorizada();
        }
        int tope = minutos(lft.getExtraMaxSemanal());
        int excedente = minutos(lft.getExcedenteMaxSemanal());
        int dobles = Math.min(extra, tope);
        int triples = Math.min(Math.max(0, extra - tope), excedente);
        int fuera = Math.max(0, extra - tope - excedente);
        int pagDobles = Math.min(pagable, tope);
        int pagTriples = Math.min(Math.max(0, pagable - tope), excedente);
        return new ResumenSemana(lunes, dias, lft, trabajadosDias, faltas, retardos, diasExtra, trab, ord, extra,
                dobles, triples, fuera, desc, pagable, pagDobles, pagTriples, porAprobar, noAutorizada);
    }

    static int minutos(BigDecimal horas) {
        return horas.multiply(BigDecimal.valueOf(60)).intValue();
    }

    int topeExtra() {
        return minutos(lft.getExtraMaxSemanal());
    }

    int porcentajeTope() {
        int tope = topeExtra();
        return tope == 0 ? 0 : (int) Math.round(extra * 100.0 / tope);
    }
}
