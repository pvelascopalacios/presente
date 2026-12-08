package mx.com.checador.empleado.importacion.dto;

import java.util.List;

/**
 * Lo que se guardó. pinsPdf (base64) solo viene si el sistema asignó PINs:
 * los PIN no se guardan en claro, así que esta es la única vez que se pueden entregar.
 */
public record ResultadoImportacionDto(
        int agregados,
        int omitidas,
        int conTurno,
        int pinsAsignados,
        int faltaRostro,
        List<String> areasCreadas,
        List<String> puestosCreados,
        List<Long> empleadoIds,
        String pinsPdf,
        String pinsPdfNombre) {
}
