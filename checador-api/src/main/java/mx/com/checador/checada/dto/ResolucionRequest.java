package mx.com.checador.checada.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ResolucionRequest(
        @NotNull(message = "Indica si se aprueba.") Boolean aprobar,
        @Size(max = 500) String comentario) {
}
