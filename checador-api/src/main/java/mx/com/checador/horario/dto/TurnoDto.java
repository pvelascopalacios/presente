package mx.com.checador.horario.dto;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;

public record TurnoDto(
        Long turnoId,
        String nombre,
        LocalTime horaEntrada,
        LocalTime horaSalida,
        Boolean cruzaMedianoche,
        Short toleranciaMin,
        Short comidaMin,
        long minutosJornadaDia,
        /** DIURNA, NOCTURNA o MIXTA (art. 60 LFT). */
        String tipoJornada,
        /** Máximo legal de la jornada ordinaria de ese tipo (art. 61). */
        int maxMinutosDia,
        BigDecimal horasSemana,
        List<Integer> diasLaborables,
        Boolean activo,
        /** FIJA o CHECADA. */
        String comidaModo,
        Short comidaToleranciaMin,
        LocalTime comidaDesde,
        LocalTime comidaHasta,
        /** FIJO, DIA o SEMANA. */
        String horarioTipo,
        LocalTime entradaHasta,
        Short minutosDia,
        Short minutosSemana,
        /** "08:00–17:00" o "flexible 8 h/día, entra 08:00–10:00" o "flexible 46 h/semana". */
        String horario) {
}
