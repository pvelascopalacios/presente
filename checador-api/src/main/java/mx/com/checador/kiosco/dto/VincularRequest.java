package mx.com.checador.kiosco.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record VincularRequest(
        @NotBlank(message = "Escribe el código de vinculación.") @Size(max = 20) String codigo,
        @Size(max = 30) String versionApp,
        /** Marca y modelo del aparato (ej. "Samsung A34"); se muestra en la ficha del empleado. */
        @Size(max = 60) String equipo) {
}
