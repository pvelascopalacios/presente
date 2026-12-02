package mx.com.checador.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank(message = "Escribe tu correo.") @Email(message = "El correo no es válido.") @Size(max = 160) String correo,
        @NotBlank(message = "Escribe tu contraseña.") @Size(max = 200) String password,
        /** Subdominio desde el que se entra (opcional). */
        @Pattern(regexp = "^$|^[a-z0-9][a-z0-9-]{1,39}$", message = "La dirección no es válida.") String clave) {
}
