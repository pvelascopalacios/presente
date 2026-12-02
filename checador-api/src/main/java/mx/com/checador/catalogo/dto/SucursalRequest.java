package mx.com.checador.catalogo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SucursalRequest(
        @NotBlank(message = "El nombre es obligatorio.") @Size(max = 120) String nombre,
        @Size(max = 300) String direccion,
        /** Vacío = la de la empresa. Ej.: America/Cancun, America/Tijuana. */
        @Size(max = 60) String zonaHoraria) {
}
