package mx.com.checador.jornada;

import mx.com.checador.domain.checada.Checada;
import mx.com.checador.domain.checada.TipoChecada;
import mx.com.checador.domain.horario.Turno;
import mx.com.checador.domain.jornada.EstadoJornada;
import org.junit.jupiter.api.Test;

import java.time.*;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Reglas del cálculo diario: ordinarias, extra (con tope por tipo de jornada), retardos, faltas y domingos. */
class JornadaCalculatorTest {

    private static final ZoneId MX = ZoneId.of("America/Mexico_City");
    private static final JornadaProperties PROPS = new JornadaProperties(15, 6, 20, 80, 3);
    private static final LocalDate LUNES = LocalDate.of(2026, 11, 23);
    private static final Instant DESPUES = LUNES.plusDays(3).atStartOfDay(MX).toInstant();

    @Test
    void diaCompletoSinExtra() {
        var r = calcular(diurno(), LUNES, false, false, entrada(LUNES, "08:00"), salida(LUNES, "17:00"));
        assertThat(r.estado()).isEqualTo(EstadoJornada.COMPLETA);
        assertThat(r.trabajados()).isEqualTo(480);   // 9 h menos 1 h de comida
        assertThat(r.ordinarios()).isEqualTo(480);
        assertThat(r.extra()).isZero();
        assertThat(r.retardo()).isZero();
    }

    @Test
    void extraDespuesDeLaJornadaDiurna() {
        var r = calcular(diurno(), LUNES, false, false, entrada(LUNES, "08:00"), salida(LUNES, "19:00"));
        assertThat(r.ordinarios()).isEqualTo(480);
        assertThat(r.extra()).isEqualTo(120);
    }

    @Test
    void menosDelMinimoNoEsExtra() {
        var r = calcular(diurno(), LUNES, false, false, entrada(LUNES, "08:00"), salida(LUNES, "17:10"));
        assertThat(r.extra()).isZero();
    }

    @Test
    void nocturnoDeSieteYMediaHorasDejaMediaHoraDeExtra() {
        Turno t = turno("22:00", "06:00", 30, 10);
        var r = calcular(t, LUNES, false, false, entrada(LUNES, "22:00"), salida(LUNES.plusDays(1), "06:00"));
        assertThat(r.trabajados()).isEqualTo(450);
        assertThat(r.ordinarios()).isEqualTo(420);   // máximo legal nocturno (art. 61)
        assertThat(r.extra()).isEqualTo(30);
    }

    @Test
    void laSalidaDelTurnoNocturnoCuentaEnElDiaDeLaEntrada() {
        Turno t = turno("22:00", "06:00", 30, 10);
        var r = calcular(t, LUNES.plusDays(1), false, false, entrada(LUNES, "22:00"), salida(LUNES.plusDays(1), "06:00"));
        assertThat(r.estado()).isEqualTo(EstadoJornada.FALTA);
    }

    @Test
    void retardoSoloDespuesDeLaTolerancia() {
        var aTiempo = calcular(diurno(), LUNES, false, false, entrada(LUNES, "08:10"), salida(LUNES, "17:00"));
        var tarde = calcular(diurno(), LUNES, false, false, entrada(LUNES, "08:11"), salida(LUNES, "17:00"));
        assertThat(aTiempo.retardo()).isZero();
        assertThat(tarde.retardo()).isEqualTo(11);
    }

    @Test
    void diaLaborableSinChecadasEsFalta() {
        var r = calcular(diurno(), LUNES, false, false);
        assertThat(r.estado()).isEqualTo(EstadoJornada.FALTA);
    }

    @Test
    void incidenciaAprobadaNoEsFalta() {
        var r = JornadaCalculator.calcular(new JornadaCalculator.Entrada(LUNES, MX, diurno(), false, false, true,
                List.of(), DESPUES, PROPS));
        assertThat(r.estado()).isEqualTo(EstadoJornada.INCIDENCIA);
    }

    @Test
    void domingoDeDescansoTrabajadoVaAparteYNoEsExtra() {
        LocalDate domingo = LUNES.minusDays(1);
        var r = calcular(diurno(), domingo, true, false, entrada(domingo, "09:00"), salida(domingo, "14:00"));
        assertThat(r.estado()).isEqualTo(EstadoJornada.DESCANSO_TRABAJADO);
        assertThat(r.descansoTrabajado()).isEqualTo(300);
        assertThat(r.extra()).isZero();
    }

    @Test
    void entradaRepetidaSeIgnora() {
        var r = calcular(diurno(), LUNES, false, false,
                entrada(LUNES, "08:00"), entrada(LUNES, "08:02"), salida(LUNES, "17:00"));
        assertThat(r.checadas()).isEqualTo(2);
        assertThat(r.trabajados()).isEqualTo(480);
    }

    @Test
    void entradaSinSalidaQuedaSinSalida() {
        var r = calcular(diurno(), LUNES, false, false, entrada(LUNES, "08:00"));
        assertThat(r.estado()).isEqualTo(EstadoJornada.SIN_SALIDA);
    }

    // ------------------------------------------------------------------

    private static JornadaCalculator.Resultado calcular(Turno t, LocalDate fecha, boolean descanso, boolean festivo,
                                                        Checada... checadas) {
        return JornadaCalculator.calcular(new JornadaCalculator.Entrada(fecha, MX, t, descanso, festivo, false,
                new ArrayList<>(List.of(checadas)), DESPUES, PROPS));
    }

    private static Turno diurno() {
        return turno("08:00", "17:00", 60, 10);
    }

    private static Turno turno(String entrada, String salida, int comida, int tolerancia) {
        Turno t = new Turno();
        t.setHoraEntrada(LocalTime.parse(entrada));
        t.setHoraSalida(LocalTime.parse(salida));
        t.setComidaMin((short) comida);
        t.setToleranciaMin((short) tolerancia);
        t.setCruzaMedianoche(!t.getHoraSalida().isAfter(t.getHoraEntrada()));
        return t;
    }

    private static Checada entrada(LocalDate f, String hora) {
        return checada(TipoChecada.ENTRADA, f, hora);
    }

    private static Checada salida(LocalDate f, String hora) {
        return checada(TipoChecada.SALIDA, f, hora);
    }

    private static Checada checada(TipoChecada tipo, LocalDate f, String hora) {
        Checada c = new Checada();
        c.setTipo(tipo);
        c.setTsChecada(f.atTime(LocalTime.parse(hora)).atZone(MX).toInstant());
        return c;
    }
}
