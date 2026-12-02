package mx.com.checador.checada.dto;

import mx.com.checador.domain.checada.ChecadaCorreccion;
import mx.com.checador.domain.checada.TipoChecada;

import java.time.Instant;

public record CorreccionDto(
        Long correccionId, Long empleadoId, String empleado, ChecadaCorreccion.Tipo tipo,
        Long checadaId, String folioAnulado, TipoChecada tipoChecada, Instant tsPropuesto, String fechaHoraLocal,
        String motivo, ChecadaCorreccion.Estado estado, Instant creadoEn, Instant resueltoEn,
        String comentarioResolucion, String folioGenerado,
        /** Quién la pidió (nombre del contador o correo del usuario). */
        String solicitadoPor,
        /** Folio de la checada que reemplazó (corrección de hora directa). */
        String folioReemplazado) {
}
