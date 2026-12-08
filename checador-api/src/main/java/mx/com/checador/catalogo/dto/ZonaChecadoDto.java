package mx.com.checador.catalogo.dto;

import jakarta.validation.constraints.*;
import mx.com.checador.domain.organizacion.Sucursal;

/**
 * Zona de checado (geocerca) de una sucursal. latitud/longitud null = sin capturar.
 * modo: APAGADA, MARCAR (la checada cuenta y pasa a revisión) o BLOQUEAR (el celular no deja checar).
 */
public record ZonaChecadoDto(
        @DecimalMin(value = "-90.0", message = "La latitud va de -90 a 90.") @DecimalMax(value = "90.0", message = "La latitud va de -90 a 90.") Double latitud,
        @DecimalMin(value = "-180.0", message = "La longitud va de -180 a 180.") @DecimalMax(value = "180.0", message = "La longitud va de -180 a 180.") Double longitud,
        @NotNull(message = "Indica el radio.") @Min(value = 50, message = "El radio mínimo es 50 m.") @Max(value = 5000, message = "El radio máximo es 5,000 m.") Integer radioM,
        @NotNull(message = "Indica qué hacer fuera de la zona.") @Pattern(regexp = "APAGADA|MARCAR|BLOQUEAR", message = "Modo no válido.") String modo) {

    public static ZonaChecadoDto de(Sucursal s) {
        return new ZonaChecadoDto(
                s.getLatitud() == null ? null : s.getLatitud().doubleValue(),
                s.getLongitud() == null ? null : s.getLongitud().doubleValue(),
                s.getZonaRadioM(), s.getZonaModo());
    }
}
