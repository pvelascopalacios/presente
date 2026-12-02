package mx.com.checador.horario.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record DiaFestivoRequest(
        @NotNull(message = "La fecha es obligatoria.") LocalDate fecha,
        @NotBlank(message = "La descripción es obligatoria.") @Size(max = 160) String descripcion,
        /** Vacío = aplica a todas las sucursales. */
        Long sucursalId) {
}
