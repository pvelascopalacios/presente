package mx.com.checador.domain.jornada;

/** Tipos de alerta. Las semanales usan como fecha de referencia el lunes de la semana. */
public enum TipoAlerta {
    EXTRA_CERCA_LIMITE(true),
    EXTRA_SEMANAL_EXCEDIDA(true),
    EXTRA_FUERA_DE_LEY(true),
    DIAS_EXTRA_EXCEDIDOS(true),
    EXTRA_DIARIA_EXCEDIDA(false),
    JORNADA_DIARIA_EXCEDIDA(false),
    SIN_SALIDA(false);

    private final boolean semanal;

    TipoAlerta(boolean semanal) {
        this.semanal = semanal;
    }

    public boolean semanal() {
        return semanal;
    }
}
