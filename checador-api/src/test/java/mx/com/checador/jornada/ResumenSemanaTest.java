package mx.com.checador.jornada;

import mx.com.checador.domain.jornada.EstadoJornada;
import mx.com.checador.domain.jornada.JornadaDia;
import mx.com.checador.domain.lft.LftParametro;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Arts. 66 y 68 LFT con los topes de 2026: 9 h al doble, 4 h más al triple; lo demás, fuera de ley. */
class ResumenSemanaTest {

    private static final LocalDate LUNES = LocalDate.of(2026, 11, 23);

    @Test
    void dentroDelTopeTodoEsDoble() {
        var s = ResumenSemana.de(LUNES, semanaConExtra(120, 120, 120), lft2026());
        assertThat(s.extra()).isEqualTo(360);
        assertThat(s.extraDobles()).isEqualTo(360);
        assertThat(s.extraTriples()).isZero();
    }

    @Test
    void pasandoElTopeVaAlTripleYDespuesFueraDeLey() {
        var s = ResumenSemana.de(LUNES, semanaConExtra(240, 240, 240, 240), lft2026()); // 16 h
        assertThat(s.extraDobles()).isEqualTo(9 * 60);
        assertThat(s.extraTriples()).isEqualTo(4 * 60);
        assertThat(s.extraFueraDeLey()).isEqualTo(3 * 60);
        assertThat(s.diasConExtra()).isEqualTo(4);
    }

    @Test
    void cuentaFaltasYRetardos() {
        List<JornadaDia> dias = semanaConExtra(0, 0);
        dias.get(0).setMinutosRetardo(12);
        JornadaDia falta = dia(LUNES.plusDays(4), EstadoJornada.FALTA, 0);
        dias.add(falta);
        var s = ResumenSemana.de(LUNES, dias, lft2026());
        assertThat(s.faltas()).isEqualTo(1);
        assertThat(s.retardos()).isEqualTo(1);
        assertThat(s.diasTrabajados()).isEqualTo(2);
    }

    private static List<JornadaDia> semanaConExtra(int... extras) {
        List<JornadaDia> l = new ArrayList<>();
        for (int i = 0; i < extras.length; i++) {
            l.add(dia(LUNES.plusDays(i), EstadoJornada.COMPLETA, extras[i]));
        }
        return l;
    }

    private static JornadaDia dia(LocalDate f, EstadoJornada estado, int extra) {
        JornadaDia d = new JornadaDia();
        d.setFecha(f);
        d.setEstado(estado);
        d.setMinutosTrabajados(estado == EstadoJornada.FALTA ? 0 : 480 + extra);
        d.setMinutosOrdinarios(estado == EstadoJornada.FALTA ? 0 : 480);
        d.setMinutosExtra(extra);
        d.setMinutosRetardo(0);
        d.setMinutosDescansoTrabajado(0);
        return d;
    }

    private static LftParametro lft2026() {
        LftParametro p = new LftParametro();
        ReflectionTestUtils.setField(p, "vigenteDesde", LocalDate.of(2026, 5, 1));
        ReflectionTestUtils.setField(p, "jornadaMaxSemanal", new BigDecimal("48"));
        ReflectionTestUtils.setField(p, "extraMaxSemanal", new BigDecimal("9"));
        ReflectionTestUtils.setField(p, "extraMaxHorasDia", new BigDecimal("4"));
        ReflectionTestUtils.setField(p, "extraMaxDiasSemana", (short) 4);
        ReflectionTestUtils.setField(p, "excedenteMaxSemanal", new BigDecimal("4"));
        ReflectionTestUtils.setField(p, "jornadaTotalMaxDia", new BigDecimal("12"));
        return p;
    }
}
