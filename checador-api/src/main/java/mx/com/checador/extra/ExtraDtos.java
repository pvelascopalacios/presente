package mx.com.checador.extra;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class ExtraDtos {

    private ExtraDtos() {
    }

    /** requiereAprobacion: la extra queda por aprobar y solo pasa a nómina lo aprobado. */
    public record ConfiguracionDto(boolean requiereAprobacion) {
    }

    public record ConfiguracionRequest(@NotNull Boolean requiereAprobacion) {
    }

    /**
     * Un día con tiempo extra. estado: POR_APROBAR, APROBADA, PARCIAL o NO_AUTORIZADA.
     * minutosAntes: si ya se había revisado sobre otros minutos (una corrección cambió la extra), cuántos eran.
     * dobles/triples: cómo se reparte la extra de ese día dentro de su semana (orientativo para decidir).
     */
    public record DiaExtraDto(Long empleadoId, String numeroEmpleado, String nombre, LocalDate fecha, String turno,
                              String entrada, String salida, int minutosExtra, String estado, Integer minutosAprobados,
                              String motivo, String revisadoPor, Instant revisadoEn, Integer minutosAntes) {
    }

    /** minutosAprobados: 0 = no autorizada; igual a la extra = aprobada; en medio = parcial (pide motivo). */
    public record RevisionItem(@NotNull Long empleadoId, @NotNull LocalDate fecha,
                               @NotNull @Min(0) Integer minutosAprobados,
                               @Size(max = 300, message = "El motivo es de máximo 300 caracteres.") String motivo) {
    }

    public record RevisarRequest(@NotEmpty(message = "No hay nada que revisar.")
                                 @Size(max = 500, message = "Revisa como máximo 500 días a la vez.")
                                 List<@Valid RevisionItem> dias) {
    }

    public record ResultadoRevisionDto(int revisados, List<String> omitidos) {
    }
}
