package mx.com.checador.kiosco.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Parte "datos" del multipart (la foto va en la parte "foto").
 * offlineUuid lo genera la tablet para cada checada: reenviarla no la duplica.
 */
public record ChecadaKioscoRequest(
        @NotBlank(message = "Falta el número de empleado.") @Pattern(regexp = "^[0-9]{1,8}$") String numeroEmpleado,
        @NotBlank(message = "Falta el PIN.") @Pattern(regexp = "^[0-9]{4,6}$") String pin,
        @NotNull(message = "Falta el identificador de la checada.") UUID offlineUuid,
        @NotNull(message = "Falta la hora de la tablet.") OffsetDateTime tsDispositivo,
        boolean sinConexion,
        /** Solo celulares (personal o de cuadrilla): dónde se checó. Las tablets no la mandan. */
        @Valid UbicacionRequest ubicacion,
        /** La persona checa con PIN porque no pasó la prueba de vida con su rostro. */
        boolean trasPruebaVida) {
}
