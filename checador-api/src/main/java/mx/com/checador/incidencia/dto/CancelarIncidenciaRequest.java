package mx.com.checador.incidencia.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CancelarIncidenciaRequest(
        @NotBlank(message = "Escribe por qué se cancela.")
        @Size(min = 5, max = 500, message = "El motivo debe tener entre 5 y 500 caracteres.") String motivo) {
}
