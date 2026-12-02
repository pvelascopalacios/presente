package mx.com.checador.checada.dto;

import java.time.Instant;

/**
 * Checada capturada sin conexión que el servidor rechazó al sincronizar.
 * empleado/empleadoId vienen vacíos si el número tecleado no existe.
 */
public record ChecadaRechazadaDto(
        Long checadaRechazadaId,
        String metodo,
        Long empleadoId,
        String empleado,
        String numeroEmpleado,
        String sucursal,
        String dispositivo,
        Instant tsDispositivo,
        /** Fecha y hora en la zona de la sucursal, "2026-11-20T08:15" (lista para un input datetime-local). */
        String fechaHoraLocal,
        String motivo,
        String fotoUrl,
        String estado,
        String nota,
        Instant atendidaEn) {
}
