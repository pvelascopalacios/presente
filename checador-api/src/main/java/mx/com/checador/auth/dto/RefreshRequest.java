package mx.com.checador.auth.dto;

import jakarta.validation.constraints.NotBlank;

public record RefreshRequest(@NotBlank(message = "Falta el token de renovación.") String refreshToken) {
}
