package mx.com.checador.consola.dto;

import java.time.Instant;

/** Un equipo de la empresa en la consola. tipo: TABLET o CUADRILLA. propiedad: RENTA o PROPIO. */
public record EquipoConsolaDto(
        Long dispositivoId, String codigo, String nombre, String sucursal, String tipo, String propiedad,
        boolean activo, boolean vinculado, Instant ultimaConexion, Integer pendientesCola) {
}
