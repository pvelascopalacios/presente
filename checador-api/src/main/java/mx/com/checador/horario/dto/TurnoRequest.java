package mx.com.checador.horario.dto;

import jakarta.validation.constraints.*;

import java.time.LocalTime;
import java.util.List;

public record TurnoRequest(
        @NotBlank(message = "El nombre es obligatorio.") @Size(max = 80) String nombre,
        @NotNull(message = "La hora de entrada es obligatoria.") LocalTime horaEntrada,
        @NotNull(message = "La hora de salida es obligatoria.") LocalTime horaSalida,
        @NotNull @Min(value = 0, message = "Mínimo 0.") @Max(value = 120, message = "Máximo 120 minutos.") Integer toleranciaMin,
        @NotNull @Min(value = 0, message = "Mínimo 0.") @Max(value = 240, message = "Máximo 240 minutos.") Integer comidaMin,
        /** ISO: 1 = lunes … 7 = domingo. Los días que no aparecen son de descanso. */
        @NotEmpty(message = "Indica al menos un día laborable.")
        List<@NotNull @Min(1) @Max(7) Integer> diasLaborables) {
}
