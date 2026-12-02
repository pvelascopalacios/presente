package mx.com.checador.checada.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AclaracionRequest(
        @NotBlank(message = "Escribe cómo se aclaró.") @Size(min = 5, max = 500, message = "Escribe cómo se aclaró (5 a 500 caracteres).")
        String aclaracion) {
}
