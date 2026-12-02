package mx.com.checador.consola.dto;

import java.math.BigDecimal;

/** Lo cobrado en un mes (pagos registrados en la consola). mes: "2026-11". */
public record CobradoMesDto(String mes, BigDecimal monto, long pagos) {
}
