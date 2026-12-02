package mx.com.checador.acuerdo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record AcuerdoRequest(
        @NotBlank(message = "La versión es obligatoria.") @Size(max = 20) String version,
        @NotBlank(message = "El título es obligatorio.") @Size(max = 160) String titulo,
        @NotBlank(message = "El texto es obligatorio.") @Size(min = 50, max = 50000, message = "El texto debe tener al menos 50 caracteres.")
        String texto,
        @NotNull(message = "Indica desde cuándo rige.") LocalDate vigenteDesde) {
}
