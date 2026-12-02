package mx.com.checador.consola.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Alta o cambio de un contador. activo se ignora en el alta. */
public record ContadorRequest(
        @NotBlank(message = "Escribe el nombre.") @Size(min = 2, max = 120, message = "El nombre debe tener de 2 a 120 caracteres.")
        String nombre,
        @NotBlank(message = "Escribe el correo.") @Email(message = "El correo no es válido.") @Size(max = 160) String correo,
        Boolean activo,
        @NotNull(message = "Indica las empresas.") List<Long> empresaIds) {
}
