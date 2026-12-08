package mx.com.checador.horario.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/** Turno fijo (turnoId) o grupo de un rol rotativo (rolGrupoId): uno de los dos. */
public record AsignacionRequest(
        Long turnoId,
        Long rolGrupoId,
        @NotNull(message = "La fecha de inicio es obligatoria.") LocalDate vigenteDesde,
        /** Vacío = sin fecha de término. */
        LocalDate vigenteHasta) {
}
