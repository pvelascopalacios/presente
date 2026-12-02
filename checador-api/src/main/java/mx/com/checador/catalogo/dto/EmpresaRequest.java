package mx.com.checador.catalogo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** La clave interna no se edita: identifica a la empresa en todo el sistema. */
public record EmpresaRequest(
        @NotBlank(message = "La razón social es obligatoria.")
        @Size(max = 200, message = "La razón social admite hasta 200 caracteres.") String razonSocial,
        @Size(max = 200, message = "El nombre comercial admite hasta 200 caracteres.") String nombreComercial,
        @Pattern(regexp = "^$|^[A-ZÑ&]{3,4}[0-9]{6}[A-Z0-9]{3}$",
                message = "El RFC no tiene un formato válido (12 o 13 caracteres, en mayúsculas).") String rfc,
        @NotBlank(message = "Elige la zona horaria.") String zonaHoraria,
        @Size(max = 500, message = "La liga admite hasta 500 caracteres.")
        @Pattern(regexp = "^$|^https?://\\S+$", message = "La liga debe empezar con http:// o https://.") String avisoPrivacidadUrl) {
}
