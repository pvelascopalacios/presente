package mx.com.checador.jornada.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Jornada de un día. Los minutos son la fuente; las horas (decimal) y "h:mm" son para mostrar. */
public record JornadaDiaDto(
        Long empleadoId,
        String numeroEmpleado,
        String nombre,
        LocalDate fecha,
        String estado,
        String incidencia,
        String turno,
        String entrada,
        String salida,
        int checadas,
        int minutosTrabajados,
        int minutosComida,
        int minutosOrdinarios,
        int minutosExtra,
        int minutosDescansoTrabajado,
        int minutosRetardo,
        int minutosSalidaAnticipada,
        String trabajado,
        BigDecimal horasExtra,
        /** DIURNA, NOCTURNA o MIXTA según el turno del día; null sin turno. */
        String tipoJornada) {
}
