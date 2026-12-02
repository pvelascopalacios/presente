package mx.com.checador.kiosco.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;

/** embedding = float32 little-endian en Base64, normalizado (norma 1). */
public record EnrolamientoRequest(
        @NotBlank @Pattern(regexp = "^[0-9]{6}$") String codigo,
        @NotBlank(message = "Falta el modelo.") String modelo,
        @NotEmpty(message = "Faltan las fotos.") @Size(max = 10) List<@Valid Plantilla> plantillas) {

    public record Plantilla(
            @NotBlank String embedding,
            @DecimalMin("0.0") @DecimalMax("1.0") Double calidad,
            @Size(max = 30) String angulo) {
    }
}
