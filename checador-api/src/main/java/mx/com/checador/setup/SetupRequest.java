package mx.com.checador.setup;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record SetupRequest(
        @NotBlank(message = "La clave es obligatoria.")
        @Pattern(regexp = "^[a-z0-9][a-z0-9-]{1,39}$", message = "Solo minúsculas, números y guiones (2 a 40).")
        String clave,
        @NotBlank(message = "La razón social es obligatoria.") @Size(max = 200) String razonSocial,
        @Size(max = 120) String nombreComercial,
        @Pattern(regexp = "^[A-ZÑ&]{3,4}[0-9]{6}[A-Z0-9]{3}$", message = "El RFC no tiene un formato válido.") String rfc,
        String zonaHoraria,
        @NotBlank(message = "El nombre de la sucursal es obligatorio.") @Size(max = 120) String sucursal,
        @NotBlank(message = "El correo es obligatorio.") @Email(message = "El correo no es válido.") @Size(max = 160) String correoAdmin,
        @NotBlank(message = "La contraseña es obligatoria.") @Size(min = 10, max = 200, message = "La contraseña debe tener al menos 10 caracteres.")
        String passwordAdmin) {
}
