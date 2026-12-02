package mx.com.checador.jornada;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Formatos de tiempo para respuestas y mensajes. */
final class Horas {

    private Horas() {
    }

    /** 485 → "8:05". */
    static String hm(int minutos) {
        return (minutos / 60) + ":" + String.format("%02d", minutos % 60);
    }

    /** 485 → 8.08 (horas con dos decimales). */
    static BigDecimal decimal(int minutos) {
        return BigDecimal.valueOf(minutos).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
    }

    /** 9.0 → "9 h", 9.5 → "9.5 h". */
    static String h(BigDecimal horas) {
        return horas.stripTrailingZeros().toPlainString() + " h";
    }

    /** 485 → "8.1 h" (para mensajes). */
    static String h(int minutos) {
        BigDecimal v = BigDecimal.valueOf(minutos).divide(BigDecimal.valueOf(60), 1, RoundingMode.HALF_UP);
        return v.stripTrailingZeros().toPlainString() + " h";
    }
}
