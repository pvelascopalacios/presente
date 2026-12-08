package mx.com.checador.jornada.dto;

import java.math.BigDecimal;

/**
 * estado: DENTRO, SALIO, POR_LLEGAR (aún dentro de su tolerancia), SIN_LLEGAR (ya pasó su hora),
 * INCIDENCIA (vacaciones, permiso… con su nombre en "incidencia"), DESCANSO, FESTIVO o SIN_TURNO.
 */
public record EnVivoEmpleadoDto(
        Long empleadoId,
        String numeroEmpleado,
        String nombre,
        String estado,
        String incidencia,
        String horaTurno,
        String entrada,
        String salida,
        int minutosHoy,
        int minutosRetardo,
        int minutosExtraSemana,
        BigDecimal extraMaxSemanal,
        int porcentajeTopeExtra,
        /** Tiempo extra que lleva hoy (calculado al momento). */
        int minutosExtraHoy) {
}
