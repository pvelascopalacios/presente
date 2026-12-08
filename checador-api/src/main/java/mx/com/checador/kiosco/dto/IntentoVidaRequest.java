package mx.com.checador.kiosco.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Parte "datos" de un intento que no pasó la prueba de vida: a quién se parecía la cara, qué gesto se pidió
 * y por qué falló. No es checada; queda en "No se registraron" con la foto para que RH lo revise.
 */
public record IntentoVidaRequest(
        @NotNull(message = "Falta el empleado reconocido.") Long empleadoId,
        @NotNull @DecimalMin("0.0") @DecimalMax("1.0") Double similitud,
        @NotNull @Pattern(regexp = "PARPADEO|GIRO|SONRISA", message = "Gesto no válido.") String reto,
        /** SIN_GESTO (no lo hizo a tiempo) u OTRA_CARA (la cara cambió a la mitad). */
        @NotNull @Pattern(regexp = "SIN_GESTO|OTRA_CARA", message = "Motivo no válido.") String motivo,
        @NotNull(message = "Falta el identificador del intento.") UUID offlineUuid,
        @NotNull(message = "Falta la hora del equipo.") OffsetDateTime tsDispositivo) {
}
