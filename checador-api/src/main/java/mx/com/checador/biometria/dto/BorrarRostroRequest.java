package mx.com.checador.biometria.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record BorrarRostroRequest(
        @NotBlank(message = "Indica el motivo.") @Size(min = 5, max = 300) String motivo) {
}
