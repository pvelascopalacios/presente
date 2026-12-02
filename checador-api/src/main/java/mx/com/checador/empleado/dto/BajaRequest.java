package mx.com.checador.empleado.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record BajaRequest(
        @NotNull(message = "La fecha de baja es obligatoria.") LocalDate fechaBaja,
        @Size(max = 300) String motivo) {
}
