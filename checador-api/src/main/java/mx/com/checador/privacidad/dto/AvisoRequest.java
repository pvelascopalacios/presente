package mx.com.checador.privacidad.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Datos que la empresa llena; el resto del aviso sale de la plantilla. */
public record AvisoRequest(
        @NotBlank(message = "Escribe quién es el responsable.") @Size(min = 3, max = 200) String responsable,
        @NotBlank(message = "Escribe el domicilio.") @Size(min = 5, max = 300) String domicilio,
        @NotBlank(message = "Escribe el correo para derechos ARCO.") @Email(message = "El correo no es válido.") @Size(max = 160)
        String correoArco,
        @NotBlank(message = "Escribe quién atiende las solicitudes.") @Size(min = 3, max = 160) String encargado) {
}
