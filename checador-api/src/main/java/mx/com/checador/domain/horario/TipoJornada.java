package mx.com.checador.domain.horario;

import java.time.Duration;
import java.time.LocalTime;

/**
 * Tipo de jornada según su horario (art. 60 LFT) y su máximo diario (art. 61):
 * diurna (entre 6:00 y 20:00) 8 h; nocturna (entre 20:00 y 6:00) 7 h; mixta (abarca ambas, con menos
 * de 3.5 h nocturnas) 7.5 h. Si una mixta tiene 3.5 h nocturnas o más, se considera nocturna.
 */
public enum TipoJornada {

    DIURNA("Diurna", 8 * 60),
    NOCTURNA("Nocturna", 7 * 60),
    MIXTA("Mixta", 7 * 60 + 30);

    /** Desde 3 h 30 min nocturnas, una jornada mixta se reputa nocturna (art. 60). */
    public static final int MIXTA_MAX_NOCTURNOS = 3 * 60 + 30;
    private static final int INICIO_NOCHE = 20 * 60;
    private static final int FIN_NOCHE = 6 * 60;

    private final String etiqueta;
    private final int maxMinutosDia;

    TipoJornada(String etiqueta, int maxMinutosDia) {
        this.etiqueta = etiqueta;
        this.maxMinutosDia = maxMinutosDia;
    }

    public String etiqueta() {
        return etiqueta;
    }

    /** Máximo legal de la jornada ordinaria en un día (art. 61). */
    public int maxMinutosDia() {
        return maxMinutosDia;
    }

    /** Clasifica un horario de entrada a salida (si la salida es menor o igual, cruza la medianoche). */
    public static TipoJornada de(LocalTime entrada, LocalTime salida) {
        int ini = entrada.getHour() * 60 + entrada.getMinute();
        int dur = (int) Duration.between(entrada, salida).toMinutes();
        if (dur <= 0) {
            dur += 24 * 60;
        }
        int nocturnos = minutosNocturnos(ini, dur);
        if (nocturnos == 0) {
            return DIURNA;
        }
        if (nocturnos == dur) {
            return NOCTURNA;
        }
        return nocturnos < MIXTA_MAX_NOCTURNOS ? MIXTA : NOCTURNA;
    }

    /** Minutos del intervalo [inicio, inicio + duración) que caen entre 20:00 y 6:00. */
    public static int minutosNocturnos(int inicioMin, int duracionMin) {
        int n = 0;
        for (int m = 0; m < duracionMin; m++) {
            int t = (inicioMin + m) % (24 * 60);
            if (t >= INICIO_NOCHE || t < FIN_NOCHE) {
                n++;
            }
        }
        return n;
    }
}
