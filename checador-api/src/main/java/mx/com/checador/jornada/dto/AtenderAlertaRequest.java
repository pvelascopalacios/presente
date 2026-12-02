package mx.com.checador.jornada.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AtenderAlertaRequest(
        @NotBlank(message = "Escribe qué se hizo con la alerta.")
        @Size(min = 5, max = 500, message = "La nota debe tener entre 5 y 500 caracteres.")
        String nota) {
}
