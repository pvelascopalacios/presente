package mx.com.checador.privacidad.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record RevocacionRequest(
        @NotNull(message = "Falta el empleado.") Long empleadoId,
        @NotNull(message = "Indica cuándo lo pidió.") LocalDate fechaSolicitud,
        @NotNull(message = "Indica cómo lo pidió.") @Pattern(regexp = "ESCRITO|CORREO|VERBAL|OTRO") String medio,
        @Size(max = 500) String nota) {
}
