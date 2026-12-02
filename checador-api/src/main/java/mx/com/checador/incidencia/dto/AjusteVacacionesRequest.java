package mx.com.checador.incidencia.dto;

import jakarta.validation.constraints.*;

/** dias positivo suma al saldo (p. ej. saldo inicial); negativo resta (días tomados antes del sistema). */
public record AjusteVacacionesRequest(
        @NotNull(message = "Indica los días.")
        @Min(value = -60, message = "El ajuste va de -60 a 60 días.")
        @Max(value = 60, message = "El ajuste va de -60 a 60 días.") Integer dias,
        @NotBlank(message = "Escribe el motivo.")
        @Size(min = 5, max = 300, message = "El motivo debe tener entre 5 y 300 caracteres.") String motivo) {
}
