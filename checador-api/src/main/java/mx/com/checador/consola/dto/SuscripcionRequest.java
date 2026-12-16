package mx.com.checador.consola.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record SuscripcionRequest(
        @NotBlank(message = "Elige un plan.") @Pattern(regexp = "BASICO|NEGOCIO|PYME|EMPRESA", message = "El plan no es válido.") String plan,
        /** Ya no se usa para cobrar (la renta sale de los equipos marcados como rentados); se acepta por compatibilidad. */
        @Min(0) @Max(50) Integer tablets,
        @NotBlank @Pattern(regexp = "MENSUAL|ANUAL", message = "La forma de pago no es válida.") String periodicidad,
        @NotNull(message = "Indica la fecha del próximo cobro.") LocalDate proximoCobro,
        LocalDate pruebaHasta,
        @NotNull Boolean suspensionAutomatica,
        @NotNull @Min(0) @Max(90) Integer diasGracia,
        @Size(max = 500) String notas) {
}
