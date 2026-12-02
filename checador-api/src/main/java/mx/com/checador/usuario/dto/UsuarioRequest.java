package mx.com.checador.usuario.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import mx.com.checador.domain.seguridad.Rol;

/** empleadoId es obligatorio para JEFE_AREA (su alcance son las áreas que dirige ese empleado). */
public record UsuarioRequest(
        @NotBlank(message = "Escribe el correo.") @Email(message = "El correo no es válido.")
        @Size(max = 160, message = "El correo admite hasta 160 caracteres.") String correo,
        @NotNull(message = "Elige el rol.") Rol rol,
        Long empleadoId) {
}
