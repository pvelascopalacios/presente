package mx.com.checador.domain.horario;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/** Art. 60 LFT: diurna 6-20, nocturna 20-6, mixta con menos de 3.5 h nocturnas; art. 61: 8 / 7 / 7.5 h. */
class TipoJornadaTest {

    @ParameterizedTest(name = "{0}–{1} es {2}")
    @CsvSource({
            "08:00, 17:00, DIURNA",
            "06:00, 14:00, DIURNA",
            "14:00, 20:00, DIURNA",
            "22:00, 06:00, NOCTURNA",
            "20:00, 04:00, NOCTURNA",
            "17:00, 00:30, NOCTURNA",
            "02:30, 10:00, NOCTURNA",
            "14:00, 22:00, MIXTA",
            "05:00, 13:00, MIXTA",
            // Exactamente 3.5 h nocturnas: ya se reputa nocturna.
            "16:00, 23:30, NOCTURNA",
            // 3 h 29 min nocturnas: sigue siendo mixta.
            "16:01, 23:29, MIXTA",
    })
    void clasificaSegunElHorario(String entrada, String salida, TipoJornada esperado) {
        assertThat(TipoJornada.de(LocalTime.parse(entrada), LocalTime.parse(salida))).isEqualTo(esperado);
    }

    @Test
    void maximoDiarioPorTipo() {
        assertThat(TipoJornada.DIURNA.maxMinutosDia()).isEqualTo(480);
        assertThat(TipoJornada.NOCTURNA.maxMinutosDia()).isEqualTo(420);
        assertThat(TipoJornada.MIXTA.maxMinutosDia()).isEqualTo(450);
    }

    @Test
    void turnoNocturnoLargoTopaEnSieteHoras() {
        Turno t = new Turno();
        t.setHoraEntrada(LocalTime.of(22, 0));
        t.setHoraSalida(LocalTime.of(6, 0));
        t.setComidaMin((short) 30);
        assertThat(t.minutosJornada()).isEqualTo(450);
        assertThat(t.minutosOrdinariosDia()).isEqualTo(420);
    }

    @Test
    void turnoDiurnoCortoUsaSuPropiaJornada() {
        Turno t = new Turno();
        t.setHoraEntrada(LocalTime.of(9, 0));
        t.setHoraSalida(LocalTime.of(15, 0));
        t.setComidaMin((short) 0);
        assertThat(t.minutosOrdinariosDia()).isEqualTo(360);
    }
}
