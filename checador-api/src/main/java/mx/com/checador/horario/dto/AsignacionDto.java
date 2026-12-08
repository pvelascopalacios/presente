package mx.com.checador.horario.dto;

import java.time.LocalDate;

/** turnoId/turno: turno fijo. rolGrupoId/rol/grupo: rol rotativo (turnoId null). */
public record AsignacionDto(
        Long empleadoTurnoId,
        Long empleadoId,
        Long turnoId,
        String turno,
        LocalDate vigenteDesde,
        LocalDate vigenteHasta,
        boolean vigenteHoy,
        Long rolGrupoId,
        Long rolId,
        String rol,
        String grupo) {
}
