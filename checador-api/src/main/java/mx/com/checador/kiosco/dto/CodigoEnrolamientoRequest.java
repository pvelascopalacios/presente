package mx.com.checador.kiosco.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record CodigoEnrolamientoRequest(
        @NotBlank(message = "Escribe el código que te dio RH.") @Pattern(regexp = "^[0-9]{6}$", message = "Son 6 dígitos.")
        String codigo) {
}
