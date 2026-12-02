package mx.com.checador.jornada.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Límites de la LFT que aplican a la semana (reforma DOF 01/05/2026). */
public record LimitesLftDto(
        LocalDate vigenteDesde,
        BigDecimal jornadaMaxSemanal,
        BigDecimal extraMaxSemanal,
        BigDecimal extraMaxHorasDia,
        int extraMaxDiasSemana,
        BigDecimal excedenteMaxSemanal,
        BigDecimal jornadaTotalMaxDia) {
}
