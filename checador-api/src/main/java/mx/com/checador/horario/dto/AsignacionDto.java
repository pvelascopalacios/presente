package mx.com.checador.horario.dto;

import java.time.LocalDate;

public record AsignacionDto(
        Long empleadoTurnoId,
        Long empleadoId,
        Long turnoId,
        String turno,
        LocalDate vigenteDesde,
        LocalDate vigenteHasta,
        boolean vigenteHoy) {
}
