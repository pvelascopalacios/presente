package mx.com.checador.consola.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ReasignarTitularRequest(
        @NotNull(message = "Elige al administrador que será el titular.") Long usuarioId,
        @NotBlank(message = "Escribe el motivo: queda en la bitácora.")
        @Size(max = 300, message = "El motivo admite hasta 300 caracteres.") String motivo) {
}
