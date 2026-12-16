package mx.com.checador.consola.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * Alta de empresa desde la consola.
 *
 * @param diasPrueba  0 = sin prueba; 30 = piloto (no se cobra ni se suspende hasta que termine)
 * @param primerCobro opcional; sin prueba, por omisión el día 1 del mes siguiente
 * @param inicioOperacion opcional; desde ese día se calculan jornadas (antes solo se guardan las checadas)
 */
public record NuevaEmpresaRequest(
        @NotBlank(message = "La dirección del panel es obligatoria.")
        @Pattern(regexp = "^[a-z0-9][a-z0-9-]{1,39}$", message = "Solo minúsculas, números y guiones (2 a 40).")
        String clave,
        @NotBlank(message = "La razón social es obligatoria.") @Size(max = 200) String razonSocial,
        @Size(max = 120) String nombreComercial,
        @Pattern(regexp = "^$|^[A-ZÑ&]{3,4}[0-9]{6}[A-Z0-9]{3}$", message = "El RFC no tiene un formato válido.") String rfc,
        String zonaHoraria,
        @NotBlank(message = "El nombre de la sucursal es obligatorio.") @Size(max = 120) String sucursal,
        @Size(max = 300) String direccion,
        @NotBlank(message = "Elige un plan.") @Pattern(regexp = "BASICO|NEGOCIO|PYME|EMPRESA", message = "El plan no es válido.") String plan,
        @NotNull(message = "Indica cuántas tablets se rentan.") @Min(0) @Max(50) Integer tablets,
        @NotBlank @Pattern(regexp = "MENSUAL|ANUAL", message = "La forma de pago no es válida.") String periodicidad,
        @NotNull @Min(0) @Max(90) Integer diasPrueba,
        LocalDate primerCobro,
        @Size(max = 160) String nombreRh,
        @NotBlank(message = "El correo del titular de la cuenta es obligatorio.") @Email(message = "El correo no es válido.")
        @Size(max = 160) String correoRh,
        LocalDate inicioOperacion) {
}
