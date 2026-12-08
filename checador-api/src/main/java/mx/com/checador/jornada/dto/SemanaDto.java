package mx.com.checador.jornada.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Resumen semanal (lunes a domingo) de un empleado contra los límites de la LFT.
 * Extra al doble = hasta el tope semanal (art. 66); al triple = lo que pasa del tope, hasta el
 * excedente permitido (art. 68); fuera de ley = lo que pasa de ambos.
 */
public record SemanaDto(
        Long empleadoId,
        String numeroEmpleado,
        String nombre,
        LocalDate lunes,
        LocalDate domingo,
        int diasTrabajados,
        int faltas,
        int retardos,
        int diasConExtra,
        int minutosTrabajados,
        int minutosOrdinarios,
        int minutosExtra,
        int minutosExtraDobles,
        int minutosExtraTriples,
        int minutosExtraFueraDeLey,
        int minutosDescansoTrabajado,
        BigDecimal horasExtra,
        int porcentajeTopeExtra,
        LimitesLftDto limites,
        List<JornadaDiaDto> dias,
        /** Lo que va a nómina, al doble y al triple (con aprobación de extra: solo lo aprobado). */
        int minutosExtraPagarDobles,
        int minutosExtraPagarTriples,
        /** Con aprobación de extra: lo que espera revisión y lo que no se autorizó. */
        int minutosExtraPorAprobar,
        int minutosExtraNoAutorizada,
        /** Turno flexible por semana: meta de minutos de la semana (null en los demás). */
        Integer minutosMetaSemana,
        /** Lo que le falta (o le faltó) para la meta; solo informativo, no descuenta nada. */
        int minutosFaltantes) {
}
