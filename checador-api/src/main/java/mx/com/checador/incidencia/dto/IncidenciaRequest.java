package mx.com.checador.incidencia.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record IncidenciaRequest(
        @NotNull(message = "Indica el empleado.") Long empleadoId,
        @NotNull(message = "Indica el tipo de incidencia.") Long tipoIncidenciaId,
        @NotNull(message = "Indica la fecha de inicio.") LocalDate fechaInicio,
        @NotNull(message = "Indica la fecha de fin.") LocalDate fechaFin,
        @Size(max = 40, message = "El folio no puede pasar de 40 caracteres.") String folio,
        @NotBlank(message = "Escribe el motivo.")
        @Size(min = 5, max = 500, message = "El motivo debe tener entre 5 y 500 caracteres.") String motivo) {
}
