package mx.com.checador.consola.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record PropiedadRequest(
        @NotBlank @Pattern(regexp = "RENTA|PROPIO", message = "Elige Rentado o Propio.") String propiedad) {
}
