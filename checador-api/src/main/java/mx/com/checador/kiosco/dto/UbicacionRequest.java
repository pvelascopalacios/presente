package mx.com.checador.kiosco.dto;

import jakarta.validation.constraints.*;

import java.time.OffsetDateTime;

/**
 * Dónde se hizo una checada desde un celular personal. El celular la toma solo al momento de checar.
 * La dirección la calcula el propio celular cuando tiene señal; si no, llega vacía y el panel
 * muestra las coordenadas.
 */
public record UbicacionRequest(
        @NotNull @DecimalMin("-90.0") @DecimalMax("90.0") Double latitud,
        @NotNull @DecimalMin("-180.0") @DecimalMax("180.0") Double longitud,
        @DecimalMin("0.0") @DecimalMax("100000.0") Double precisionM,
        OffsetDateTime tsUbicacion,
        @Size(max = 300) String direccion,
        /** Android: la ubicación viene de una app que la inventa. Null en versiones anteriores de la app o en iPhone. */
        Boolean simulada) {
}
