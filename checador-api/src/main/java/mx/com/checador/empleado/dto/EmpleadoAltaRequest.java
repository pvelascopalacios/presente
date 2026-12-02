package mx.com.checador.empleado.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Alta: los datos del empleado más su PIN inicial. */
public record EmpleadoAltaRequest(
        @NotNull @Valid EmpleadoRequest empleado,
        @NotNull(message = "El PIN es obligatorio.") @Pattern(regexp = "^[0-9]{4,6}$", message = "El PIN debe tener de 4 a 6 dígitos.")
        String pin) {
}
