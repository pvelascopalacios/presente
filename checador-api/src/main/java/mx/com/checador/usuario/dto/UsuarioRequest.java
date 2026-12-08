package mx.com.checador.usuario.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import mx.com.checador.domain.seguridad.Rol;

import java.util.List;

/**
 * rol ADMIN_RH: puede todo y ve a toda la empresa (lo demás se ignora).
 * rol JEFE_AREA (usuario con permisos):
 *   plantilla JEFE_AREA, SUPERVISOR, CONSULTA o PERSONALIZADO (si no viene: JEFE_AREA). Con una plantilla que no es
 *   PERSONALIZADO, los permisos son los de la plantilla; con PERSONALIZADO, los de la lista.
 *   alcance TODO, SUCURSALES (con la lista de sucursales) o AREAS (necesita el empleado ligado). Si no viene: AREAS.
 */
public record UsuarioRequest(
        @NotBlank(message = "Escribe el correo.") @Email(message = "El correo no es válido.")
        @Size(max = 160, message = "El correo admite hasta 160 caracteres.") String correo,
        @NotNull(message = "Elige el rol.") Rol rol,
        Long empleadoId,
        @Size(max = 20) String plantilla,
        @Size(max = 30) List<String> permisos,
        @Size(max = 20) String alcance,
        @Size(max = 200) List<Long> sucursales) {
}
