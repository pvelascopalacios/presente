package mx.com.checador.dispositivo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** tipo: TABLET (por omisión) o CUADRILLA. */
public record DispositivoRequest(
        @NotBlank(message = "El código es obligatorio.")
        @Pattern(regexp = "^[A-Z0-9-]{2,20}$", message = "Mayúsculas, números y guiones; ej. ENT-01.") String codigo,
        @Size(max = 80) String nombre,
        @NotNull(message = "La sucursal es obligatoria.") Long sucursalId,
        @Pattern(regexp = "TABLET|CUADRILLA", message = "El tipo de equipo no es válido.") String tipo) {
}
