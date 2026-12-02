package mx.com.checador.checada.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** CORREGIDA: RH ya solicitó la corrección; DESCARTADA: no procede (con nota obligatoria). */
public record AtenderRechazoRequest(
        @NotNull(message = "Indica cómo se atendió.")
        @Pattern(regexp = "CORREGIDA|DESCARTADA", message = "El estado debe ser CORREGIDA o DESCARTADA.") String estado,
        @Size(max = 500, message = "La nota admite hasta 500 caracteres.") String nota) {
}
