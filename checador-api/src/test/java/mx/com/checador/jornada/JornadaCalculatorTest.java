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
    void checarDeMasEnLaMananaNoSeVuelveExtra() {
        // 08:00 entrada, 08:05 "¿ya checé?" (queda como salida), 08:10 entrada, 17:00 salida.
        var r = calcular(diurno(), LUNES, false, false, entrada(LUNES, "08:00"), salida(LUNES, "08:05"),
                entrada(LUNES, "08:10"), salida(LUNES, "17:00"));
        assertThat(r.comida()).isEqualTo(60);        // 5 min de hueco + 55 que faltaban
        assertThat(r.trabajados()).isEqualTo(480);   // igual que si hubiera checado una sola vez
        assertThat(r.extra()).isZero();
    }

    @Test
    void huecoMayorQueLaComidaNoDescuentaMas() {
        var r = calcular(diurno(), LUNES, false, false, entrada(LUNES, "08:00"), salida(LUNES, "13:00"),
                entrada(LUNES, "14:30"), salida(LUNES, "17:00"));
        assertThat(r.comida()).isEqualTo(90);
        assertThat(r.trabajados()).isEqualTo(450);
    }

    @Test
    void diaCortoConChecadaDeMasNoDescuentaComida() {
        var r = calcular(diurno(), LUNES, false, false, entrada(LUNES, "08:00"), salida(LUNES, "08:05"),
                entrada(LUNES, "08:10"), salida(LUNES, "12:00"));
        assertThat(r.comida()).isEqualTo(5);
        assertThat(r.trabajados()).isEqualTo(235);   // menos de 6 h: no se descuenta comida (igual que hoy)
    }

    @Test
    void entradaSinSalidaQuedaSinSalida() {
        var r = calcular(diurno(), LUNES, false, false, entrada(LUNES, "08:00"));
        assertThat(r.estado()).isEqualTo(EstadoJornada.SIN_SALIDA);
    }

    // ------------------------------------------------------------------

    // ----- Comida checada -----

    @Test
    void comidaChecadaLargaAnotaElExceso() {
        var r = calcular(conComidaChecada(), LUNES, false, false, entrada(LUNES, "07:56"), salida(LUNES, "14:02"),
                entrada(LUNES, "15:14"), salida(LUNES, "17:03"));
        assertThat(r.comida()).isEqualTo(72);
        assertThat(r.trabajados()).isEqualTo(475);
        assertThat(r.comidaExceso()).isEqualTo(12);
        assertThat(r.salidaAnticipada()).isZero();
        assertThat(LocalTime.ofInstant(r.comidaInicio(), MX)).isEqualTo(LocalTime.of(14, 2));
        assertThat(LocalTime.ofInstant(r.comidaFin(), MX)).isEqualTo(LocalTime.of(15, 14));
    }

    @Test
    void comidaDentroDeLaToleranciaNoEsExceso() {
        var r = calcular(conComidaChecada(), LUNES, false, false, entrada(LUNES, "08:00"), salida(LUNES, "14:00"),
                entrada(LUNES, "15:05"), salida(LUNES, "17:00"));
        assertThat(r.comidaExceso()).isZero();
    }

    @Test
    void sinChecarLaComidaSeDescuentaFijaYSeMarca() {
        var r = calcular(conComidaChecada(), LUNES, false, false, entrada(LUNES, "08:00"), salida(LUNES, "17:00"));
        assertThat(r.trabajados()).isEqualTo(480);
        assertThat(r.comidaNoChecada()).isTrue();
    }

    @Test
    void mientrasComeLaJornadaSigueEnCurso() {
        var r = JornadaCalculator.calcular(new JornadaCalculator.Entrada(LUNES, MX, conComidaChecada(), false, false,
                false, List.of(entrada(LUNES, "08:00"), salida(LUNES, "14:02")),
                LUNES.atTime(14, 30).atZone(MX).toInstant(), PROPS));
        assertThat(r.estado()).isEqualTo(EstadoJornada.EN_CURSO);
        assertThat(r.comiendo()).isTrue();
        assertThat(r.salidaAnticipada()).isZero();
        assertThat(r.salida()).isNull();
    }

    @Test
    void siSaleAComerYNoRegresaEsSuSalida() {
        var r = calcular(conComidaChecada(), LUNES, false, false, entrada(LUNES, "08:00"), salida(LUNES, "14:02"));
        assertThat(r.estado()).isEqualTo(EstadoJornada.COMPLETA);
        assertThat(r.salidaAnticipada()).isEqualTo(178);
        assertThat(r.comidaNoChecada()).isFalse();
    }

    // ------------------------------------------------------------------ turno flexible

    @Test
    void flexiblePorDiaNoEsRetardoDentroDelRango() {
        var r = calcular(porDia(), LUNES, false, false, entrada(LUNES, "09:42"), salida(LUNES, "18:42"));
        assertThat(r.retardo()).isZero();
        assertThat(r.trabajados()).isEqualTo(480);
        assertThat(r.extra()).isZero();
        assertThat(r.salidaAnticipada()).isZero();
    }

    @Test
    void flexiblePorDiaEsRetardoDespuesDelRango() {
        var r = calcular(porDia(), LUNES, false, false, entrada(LUNES, "10:25"), salida(LUNES, "19:25"));
        assertThat(r.retardo()).isEqualTo(25);
    }

    @Test
    void flexiblePorDiaExtraAlPasarLasHorasDelDia() {
        var r = calcular(porDia(), LUNES, false, false, entrada(LUNES, "08:15"), salida(LUNES, "19:15"));
        assertThat(r.ordinarios()).isEqualTo(480);
        assertThat(r.extra()).isEqualTo(120);
    }

    @Test
    void flexiblePorDiaSalidaAnticipadaEsLoQueLeFaltoDelDia() {
        var r = calcular(porDia(), LUNES, false, false, entrada(LUNES, "09:00"), salida(LUNES, "16:30"));
        assertThat(r.trabajados()).isEqualTo(390);   // 7:30 menos 1 h de comida
        assertThat(r.salidaAnticipada()).isEqualTo(90);
    }

    @Test
    void flexiblePorSemanaSinRetardosNiSalidaAnticipada() {
        var r = calcularSemana(porSemana(), LUNES, 0, entrada(LUNES, "11:30"), salida(LUNES, "15:00"));
        assertThat(r.retardo()).isZero();
        assertThat(r.salidaAnticipada()).isZero();
        assertThat(r.extra()).isZero();
    }

    @Test
    void flexiblePorSemanaLaExtraEmpiezaAlPasarLaMeta() {
        // Lleva 42 h de 46; el viernes trabaja 11:15 → 4 h ordinarias y 7:15 extra.
        var r = calcularSemana(porSemana(), LUNES.plusDays(4), 42 * 60,
                entrada(LUNES.plusDays(4), "09:05"), salida(LUNES.plusDays(4), "21:20"));
        assertThat(r.trabajados()).isEqualTo(675);
        assertThat(r.ordinarios()).isEqualTo(240);
        assertThat(r.extra()).isEqualTo(435);
    }

    @Test
    void flexiblePorSemanaYaPasadaLaMetaTodoEsExtra() {
        var r = calcularSemana(porSemana(), LUNES.plusDays(5), 47 * 60,
                entrada(LUNES.plusDays(5), "10:00"), salida(LUNES.plusDays(5), "12:10"));
        assertThat(r.ordinarios()).isZero();
        assertThat(r.extra()).isEqualTo(130);
    }

    @Test
    void flexiblePorSemanaDiaLaborableSinChecadasSigueSiendoFalta() {
        var r = calcularSemana(porSemana(), LUNES, 0);
        assertThat(r.estado()).isEqualTo(EstadoJornada.FALTA);
    }

    private static Turno porDia() {
        Turno t = turno("08:00", "19:00", 60, 0);
        t.setHorarioTipo("DIA");
        t.setEntradaHasta(LocalTime.of(10, 0));
        t.setMinutosDia((short) 480);
        return t;
    }

    private static Turno porSemana() {
        Turno t = turno("06:00", "22:00", 60, 0);
        t.setHorarioTipo("SEMANA");
        t.setMinutosSemana((short) (46 * 60));
        return t;
    }

    private static JornadaCalculator.Resultado calcularSemana(Turno t, LocalDate fecha, int previos, Checada... checadas) {
        return JornadaCalculator.calcular(new JornadaCalculator.Entrada(fecha, MX, t, false, false, false,
                new ArrayList<>(List.of(checadas)), DESPUES.plusSeconds(7 * 86400L), PROPS, previos));
    }

    private static Turno conComidaChecada() {
        Turno t = diurno();
        t.setComidaModo("CHECADA");
        t.setComidaDesde(LocalTime.of(13, 0));
        t.setComidaHasta(LocalTime.of(16, 0));
        t.setComidaToleranciaMin((short) 10);
        return t;
    }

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
