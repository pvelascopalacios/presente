package mx.com.checador.checada.dto;

import mx.com.checador.domain.checada.MetodoRegistro;
import mx.com.checador.domain.checada.TipoChecada;

import java.time.Instant;

/**
 * estadoRevision: AUTOMATICA (no requería revisión), POR_REVISAR, CONFIRMADA o RECHAZADA.
 * fotoUrl vence a los 10 minutos.
 */
public record ChecadaDto(
        Long checadaId, String folio, Long empleadoId, String numeroEmpleado, String empleado,
        TipoChecada tipo, MetodoRegistro metodo, Instant tsChecada, String fechaLocal, String horaLocal,
        boolean sinConexion, String dispositivo, String estadoRevision, String motivoRevision,
        boolean anulada, String fotoUrl,
        /** Similitud del rostro (0 a 1) que calculó la tablet; null si no fue por rostro. */
        Double scoreRostro,
        /** Corrección que generó esta checada (método CORRECCION); sirve para revertirla. */
        Long correccionId,
        /** Si el trabajador ya vio la corrección: DE_ACUERDO, DESACUERDO, ACLARADO o PENDIENTE (null = no aplica). */
        String enterado,
        /** Se hizo desde un celular (personal del empleado o de cuadrilla). */
        boolean movil,
        /** Dónde se hizo la checada móvil; null en tablets o si el celular no tuvo ubicación. */
        UbicacionDto ubicacion,
        /** Cuándo llegó al servidor (difiere de la hora de la checada si se hizo sin señal). */
        Instant tsServidor, String horaServidorLocal,
        /** Gesto de la prueba de vida que pasó: PARPADEO, GIRO o SONRISA. null si no se pidió. */
        String pruebaVida) {

    /**
     * simulada: Android avisó que venía de una app que inventa la ubicación (null = no se sabe).
     * anterior: la checada con ubicación inmediatamente anterior del mismo empleado, para ver en el mapa
     * de dónde "saltó"; null si no hay.
     */
    /**
     * zona: DENTRO, FUERA o IMPRECISA contra la zona de checado de la sucursal al momento de checar;
     * null si la sucursal no tenía zona. distanciaM: metros al punto de la sucursal; zonaRadioM: el radio de entonces.
     */
    public record UbicacionDto(double latitud, double longitud, Double precisionM, String direccion,
                               Boolean simulada, UbicacionAnteriorDto anterior,
                               String zona, Double distanciaM, Integer zonaRadioM) {
    }

    public record UbicacionAnteriorDto(double latitud, double longitud, String direccion, Instant tsChecada) {
    }
}
