package mx.com.checador.incidencia.dto;

import java.time.Instant;
import java.time.LocalDate;

public record IncidenciaDto(
        Long incidenciaId,
        Long empleadoId,
        String numeroEmpleado,
        String nombre,
        Long tipoIncidenciaId,
        String tipo,
        String claveTipo,
        boolean conGoce,
        LocalDate fechaInicio,
        LocalDate fechaFin,
        int diasLaborables,
        String folio,
        String motivo,
        String estado,
        Instant creadoEn,
        Instant resueltoEn,
        String comentarioResolucion,
        Instant canceladoEn,
        String motivoCancelacion,
        /** La pidió el propio empleado desde su portal. */
        boolean desdePortal) {
}
