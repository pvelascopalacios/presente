package mx.com.checador.consola.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record MiembroRequest(
        @NotBlank(message = "Escribe el nombre.") @Size(min = 2, max = 120) String nombre,
        @NotBlank(message = "Escribe el correo.") @Email(message = "El correo no es válido.") @Size(max = 160) String correo,
        @NotBlank @Pattern(regexp = "DUENO|COBRANZA|SOPORTE|VENTAS", message = "Elige un rol.") String rol,
        Boolean activo) {
}
