package mx.com.checador.empleado.importacion.dto;

import java.util.List;

/** Resultado de revisar el archivo, sin guardar nada. */
public record RevisionImportacionDto(
        int total,
        int listas,
        int conAviso,
        int conError,
        List<FilaImportacionDto> filas) {

    /** estado: LISTA, AVISO o ERROR. */
    public record FilaImportacionDto(
            int fila,
            String estado,
            String numero,
            String nombre,
            String sucursal,
            String area,
            String puesto,
            String turno,
            List<String> mensajes,
            /** Valores originales de la fila, para regresar al usuario las filas con error. */
            java.util.Map<String, String> original) {
    }
}
