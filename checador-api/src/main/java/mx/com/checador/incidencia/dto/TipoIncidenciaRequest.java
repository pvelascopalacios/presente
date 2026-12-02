package mx.com.checador.incidencia.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record TipoIncidenciaRequest(
        @NotBlank(message = "Indica la clave.")
        @Pattern(regexp = "^[A-Z][A-Z0-9_]{1,29}$", message = "La clave va en mayúsculas, sin espacios (p. ej. LUTO).")
        String clave,
        @NotBlank(message = "Indica el nombre.")
        @Size(min = 3, max = 60, message = "El nombre debe tener entre 3 y 60 caracteres.")
        String nombre,
        @NotNull(message = "Indica si el día se paga.")
        Boolean conGoce,
        Boolean descuentaVacaciones,
        Boolean requiereFolio,
        Boolean activo) {
}
