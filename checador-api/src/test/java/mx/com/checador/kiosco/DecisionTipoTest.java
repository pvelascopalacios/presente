package mx.com.checador.kiosco;

import mx.com.checador.domain.checada.TipoChecada;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static mx.com.checador.domain.checada.TipoChecada.ENTRADA;
import static mx.com.checador.domain.checada.TipoChecada.SALIDA;
import static org.assertj.core.api.Assertions.assertThat;

/** Turno fijo 09:00–18:00: desde las 17:00 una "entrada" ya cuenta como salida para RH. */
class DecisionTipoTest {

    private static final LocalDate HOY = LocalDate.of(2026, 12, 9);
    private static final DecisionTipo.HorarioFijo NUEVE_A_SEIS =
            new DecisionTipo.HorarioFijo(LocalTime.of(9, 0), LocalTime.of(18, 0), h -> false);
    /** Comida checada de 14:00 a 15:00. */
    private static final DecisionTipo.HorarioFijo CON_COMIDA = new DecisionTipo.HorarioFijo(
            LocalTime.of(9, 0), LocalTime.of(18, 0), h -> !h.isBefore(LocalTime.of(14, 0)) && !h.isAfter(LocalTime.of(15, 0)));

    private static LocalDateTime hoy(int h, int m) {
        return HOY.atTime(h, m);
    }

    private static DecisionTipo.Decision decidir(TipoChecada alternancia, DecisionTipo.HorarioFijo h, LocalDateTime ahora,
                                                 TipoChecada ultima, LocalDateTime cuando) {
        return DecisionTipo.decidir(alternancia, h, ahora, ultima, cuando);
    }

    @Test
    void laAlternanciaDeSalidaSiempreManda() {
        var d = decidir(SALIDA, NUEVE_A_SEIS, hoy(18, 0), ENTRADA, hoy(9, 0));
        assertThat(d.tipo()).isEqualTo(SALIDA);
        assertThat(d.aviso()).isEqualTo(DecisionTipo.Aviso.NINGUNO);
    }

    @Test
    void entradaNormalYConRetardoSiguenSiendoEntrada() {
        assertThat(decidir(ENTRADA, NUEVE_A_SEIS, hoy(8, 55), null, null).tipo()).isEqualTo(ENTRADA);
        assertThat(decidir(ENTRADA, NUEVE_A_SEIS, hoy(11, 30), null, null).tipo()).isEqualTo(ENTRADA);
        assertThat(decidir(ENTRADA, NUEVE_A_SEIS, hoy(16, 59), null, null).tipo()).isEqualTo(ENTRADA);
    }

    @Test
    void sinEntradaCercaDeLaSalidaEsSalidaParaRevisar() {
        var d = decidir(ENTRADA, NUEVE_A_SEIS, hoy(17, 0), null, null);
        assertThat(d.tipo()).isEqualTo(SALIDA);
        assertThat(d.aviso()).isEqualTo(DecisionTipo.Aviso.SALIDA_SIN_ENTRADA);
        assertThat(d.motivo()).isEqualTo(DecisionTipo.MOTIVO_SIN_ENTRADA);
        // Su última checada fue ayer: igual cuenta como salida sin entrada.
        var ayer = decidir(ENTRADA, NUEVE_A_SEIS, hoy(18, 33), SALIDA, hoy(18, 0).minusDays(1));
        assertThat(ayer.aviso()).isEqualTo(DecisionTipo.Aviso.SALIDA_SIN_ENTRADA);
    }

    @Test
    void segundaSalidaDelDiaEsSalidaRepetida() {
        var d = decidir(ENTRADA, NUEVE_A_SEIS, hoy(18, 52), SALIDA, hoy(18, 40));
        assertThat(d.tipo()).isEqualTo(SALIDA);
        assertThat(d.aviso()).isEqualTo(DecisionTipo.Aviso.SALIDA_REPETIDA);
    }

    @Test
    void regresoDeComidaNoSeConfundeConSalida() {
        // Turno corto 13:00–16:00 con comida checada hasta 15:00: regresa a las 15:10 (ventana desde 15:00).
        var corto = new DecisionTipo.HorarioFijo(LocalTime.of(13, 0), LocalTime.of(16, 0),
                h -> !h.isBefore(LocalTime.of(14, 0)) && !h.isAfter(LocalTime.of(15, 0)));
        var d = decidir(ENTRADA, corto, hoy(15, 10), SALIDA, hoy(14, 5));
        assertThat(d.tipo()).isEqualTo(ENTRADA);
        // Turno normal: regreso a las 15:00 está fuera de la ventana; entrada de siempre.
        assertThat(decidir(ENTRADA, CON_COMIDA, hoy(15, 0), SALIDA, hoy(14, 0)).tipo()).isEqualTo(ENTRADA);
    }

    @Test
    void turnoCortoUsaUnTercioDeVentana() {
        // 4 h → ventana de 60 min; 2 h → ventana de 40 min.
        var dosHoras = new DecisionTipo.HorarioFijo(LocalTime.of(10, 0), LocalTime.of(12, 0), h -> false);
        assertThat(decidir(ENTRADA, dosHoras, hoy(11, 19), null, null).tipo()).isEqualTo(ENTRADA);
        assertThat(decidir(ENTRADA, dosHoras, hoy(11, 20), null, null).tipo()).isEqualTo(SALIDA);
    }

    @Test
    void sinHorarioFijoSoloCuentaLaAlternancia() {
        var d = decidir(ENTRADA, null, hoy(23, 0), SALIDA, hoy(18, 0));
        assertThat(d.tipo()).isEqualTo(ENTRADA);
        assertThat(d.aviso()).isEqualTo(DecisionTipo.Aviso.NINGUNO);
    }

    @Test
    void reconoceLaChecadaGuardada() {
        assertThat(DecisionTipo.puntualidadGuardada(SALIDA, "Reloj desfasado; " + DecisionTipo.MOTIVO_SIN_ENTRADA))
                .isEqualTo(DecisionTipo.SALIDA_SIN_ENTRADA);
        assertThat(DecisionTipo.puntualidadGuardada(SALIDA, DecisionTipo.MOTIVO_REPETIDA))
                .isEqualTo(DecisionTipo.SALIDA_REPETIDA);
        assertThat(DecisionTipo.puntualidadGuardada(ENTRADA, DecisionTipo.MOTIVO_SIN_ENTRADA)).isNull();
        assertThat(DecisionTipo.puntualidadGuardada(SALIDA, "Coincidencia baja (0.70)")).isNull();
        assertThat(DecisionTipo.puntualidadGuardada(SALIDA, null)).isNull();
    }
}
