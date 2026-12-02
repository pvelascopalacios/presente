package mx.com.checador.horario.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record AsignacionRequest(
        @NotNull(message = "El turno es obligatorio.") Long turnoId,
        @NotNull(message = "La fecha de inicio es obligatoria.") LocalDate vigenteDesde,
        /** Vacío = sin fecha de término. */
        LocalDate vigenteHasta) {
}
