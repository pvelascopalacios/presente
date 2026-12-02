package mx.com.checador.consola.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ConsolaPasswordRequest(
        @NotBlank(message = "Escribe tu contraseña actual.") @Size(max = 200) String actual,
        @NotBlank(message = "Escribe la contraseña nueva.")
        @Size(min = 12, max = 200, message = "La contraseña de la consola debe tener al menos 12 caracteres.") String nueva) {
}
