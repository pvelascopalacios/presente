package mx.com.checador.contador.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ContadorPasswordRequest(
        @NotBlank(message = "Escribe tu contraseña actual.") @Size(max = 200) String actual,
        @NotBlank(message = "Escribe la contraseña nueva.")
        @Size(min = 10, max = 200, message = "La contraseña debe tener al menos 10 caracteres.") String nueva) {
}
