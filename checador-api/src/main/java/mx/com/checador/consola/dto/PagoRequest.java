package mx.com.checador.consola.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/** MENSUALIDAD adelanta el próximo cobro un mes; ANUALIDAD, doce. */
public record PagoRequest(
        @NotNull(message = "Indica la fecha del pago.") LocalDate fecha,
        @NotNull(message = "Indica el monto.") @DecimalMin(value = "0.01", message = "El monto debe ser mayor a cero.")
        @Digits(integer = 10, fraction = 2) BigDecimal monto,
        @NotBlank @Pattern(regexp = "MENSUALIDAD|ANUALIDAD|INSTALACION|OTRO", message = "El concepto no es válido.") String concepto,
        @NotBlank @Pattern(regexp = "TRANSFERENCIA|DEPOSITO|EFECTIVO|TARJETA|OTRO", message = "El método no es válido.") String metodo,
        @Size(max = 120) String referencia) {
}
