package mx.com.checador.kiosco.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Parte "datos" del multipart de una checada por rostro. La comparación la hace la tablet;
 * aquí llega a quién reconoció, con qué similitud y la probabilidad de suplantación.
 */
public record ChecadaFacialRequest(
        @NotNull(message = "Falta el empleado reconocido.") Long empleadoId,
        @NotNull @DecimalMin("0.0") @DecimalMax("1.0") Double similitud,
        @DecimalMin("0.0") @DecimalMax("1.0") Double suplantacion,
        @NotBlank(message = "Falta el modelo.") String modelo,
        @NotNull(message = "Falta el identificador de la checada.") UUID offlineUuid,
        @NotNull(message = "Falta la hora de la tablet.") OffsetDateTime tsDispositivo,
        boolean sinConexion,
        /** Opcional: vector del rostro de esta checada (Base64, float32 LE). Si la coincidencia es alta,
         *  se guarda como plantilla AUTO para que el sistema se adapte (luz del lugar, lentes, corte de pelo). */
        String plantilla,
        @DecimalMin("0.0") @DecimalMax("1.0") Double calidad,
        /** Solo celulares (personal o de cuadrilla): dónde se checó. Las tablets no la mandan. */
        @Valid UbicacionRequest ubicacion,
        /** Gesto de la prueba de vida que pasó en la tablet: PARPADEO, GIRO o SONRISA. null si no se pidió. */
        @Pattern(regexp = "PARPADEO|GIRO|SONRISA", message = "Prueba de vida no válida.") String pruebaVida) {
}
