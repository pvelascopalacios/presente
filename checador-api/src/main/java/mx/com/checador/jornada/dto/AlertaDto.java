package mx.com.checador.jornada.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record AlertaDto(
        Long alertaId,
        Long empleadoId,
        String numeroEmpleado,
        String nombre,
        String tipo,
        boolean semanal,
        LocalDate fechaReferencia,
        String detalle,
        BigDecimal valor,
        BigDecimal limite,
        String estado,
        String nota,
        Instant atendidaEn,
        Instant creadoEn) {
}
