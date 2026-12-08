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
        String tipoJornada,
        /** Comida checada: salida a comer y regreso ("14:02", "15:14"); null si no hubo. */
        String comidaInicio,
        String comidaFin,
        /** Minutos de más sobre la comida del turno (0 si estuvo dentro de la tolerancia). */
        int minutosComidaExceso,
        /** El turno pide checar la comida y solo checó entrada y salida (se descontó fija). */
        boolean comidaNoChecada,
        /** Con aprobación de extra: POR_APROBAR, APROBADA, PARCIAL o NO_AUTORIZADA; null si no se pide. */
        String extraEstado,
        /** Lo aprobado para nómina (null mientras está por aprobar o si no se pide aprobación). */
        Integer minutosExtraAprobados) {
}
