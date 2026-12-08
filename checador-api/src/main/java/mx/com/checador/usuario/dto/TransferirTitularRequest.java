package mx.com.checador.usuario.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record TransferirTitularRequest(
        @NotNull(message = "Elige al administrador que será el titular.") Long usuarioId,
        @NotBlank(message = "Escribe tu contraseña para confirmar.") String password) {
}
