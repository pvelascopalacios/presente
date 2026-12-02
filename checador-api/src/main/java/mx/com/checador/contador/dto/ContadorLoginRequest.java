package mx.com.checador.contador.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ContadorLoginRequest(
        @NotBlank(message = "Escribe tu correo.") @Email(message = "El correo no es válido.") @Size(max = 160) String correo,
        @NotBlank(message = "Escribe tu contraseña.") @Size(max = 200) String password) {
}
