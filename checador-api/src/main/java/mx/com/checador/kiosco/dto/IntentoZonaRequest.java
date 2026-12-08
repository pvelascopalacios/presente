package mx.com.checador.kiosco.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * El celular no dejó checar porque estaba fuera de la zona de la sucursal. No es una checada:
 * queda en "No se registraron" para que RH vea quién lo intentó y desde dónde.
 * En cuadrilla todavía no se sabe quién es (no se abrió la cámara): empleadoId va null.
 */
public record IntentoZonaRequest(
        @NotNull(message = "Falta el identificador del intento.") UUID offlineUuid,
        Long empleadoId,
        @NotNull(message = "Falta la hora del equipo.") OffsetDateTime tsDispositivo,
        @NotNull(message = "Falta la ubicación.") @Valid UbicacionRequest ubicacion) {
}
