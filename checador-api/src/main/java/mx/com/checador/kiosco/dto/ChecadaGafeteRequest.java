package mx.com.checador.kiosco.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Parte "datos" del multipart de una checada con gafete (la foto del momento va en "foto").
 * qr: lo que leyó la cámara ("PRS1.código"). similitud: si en la foto se vio una cara y el empleado tiene
 * rostro registrado, qué tanto se parece (la tablet compara contra las plantillas de ese empleado); null si no.
 */
public record ChecadaGafeteRequest(
        @NotBlank(message = "Falta el código del gafete.") @Size(max = 80) String qr,
        @DecimalMin("0.0") @DecimalMax("1.0") Double similitud,
        @NotNull(message = "Falta el identificador de la checada.") UUID offlineUuid,
        @NotNull(message = "Falta la hora de la tablet.") OffsetDateTime tsDispositivo,
        boolean sinConexion,
        /** Solo celulares de cuadrilla: dónde se checó. */
        @Valid UbicacionRequest ubicacion) {
}
