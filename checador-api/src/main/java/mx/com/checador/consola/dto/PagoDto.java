package mx.com.checador.consola.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record PagoDto(Long pagoId, LocalDate fecha, BigDecimal monto, String concepto, String metodo,
                      String referencia, LocalDate cubreHasta, Instant creadoEn) {
}
