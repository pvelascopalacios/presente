package mx.com.checador.catalogo.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SucursalRequest(
        @NotBlank(message = "El nombre es obligatorio.") @Size(max = 120) String nombre,
        @Size(max = 300) String direccion,
        /** Vacío = la de la empresa. Ej.: America/Cancun, America/Tijuana. */
        @Size(max = 60) String zonaHoraria,
        /** Registro patronal (IMSS) por defecto de su gente; vacío = sin capturar. */
        Long registroPatronalId,
        /** Zona de checado. Null = no cambia (pantallas que no la editan). */
        @Valid ZonaChecadoDto zona) {
}
