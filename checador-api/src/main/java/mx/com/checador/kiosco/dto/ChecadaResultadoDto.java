package mx.com.checador.kiosco.dto;

import mx.com.checador.domain.checada.TipoChecada;

import java.time.Instant;

/**
 * Respuesta a la tablet.
 * puntualidad: A_TIEMPO, RETARDO, SALIDA_ANTICIPADA, DESCANSO, SIN_TURNO, SIN_EVALUAR,
 * COMIDA_SALIDA (minutos = duración de la comida), COMIDA_REGRESO (minutos = lo que duró) o
 * COMIDA_TARDE (minutos = lo que se pasó).
 * duplicada = la tablet reenvió una checada ya registrada (o el empleado checó dos veces seguidas).
 */
public record ChecadaResultadoDto(
        String folio,
        TipoChecada tipo,
        String empleado,
        Instant tsChecada,
        String horaLocal,
        String puntualidad,
        Integer minutos,
        String turno,
        boolean requiereRevision,
        boolean acuerdoPendiente,
        boolean duplicada,
        /** Correcciones de su hora que el trabajador aún no ha visto; la tablet le pregunta si está de acuerdo. */
        java.util.List<mx.com.checador.checada.dto.CorreccionAvisoDto> correcciones,
        Long empleadoId) {
}
