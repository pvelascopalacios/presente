package mx.com.checador.dispositivo.dto;

import java.time.Instant;

/**
 * enLinea = reportó estado en los últimos 5 minutos.
 * tipo: TABLET o CUADRILLA. propiedad: RENTA (se cobra cada mes) o PROPIO (lo compró el cliente).
 */
public record DispositivoDto(
        Long dispositivoId, String codigo, String nombre, Long sucursalId, String sucursal,
        boolean vinculado, Instant vinculadoEn, boolean enLinea, Instant ultimaConexion,
        String versionApp, Short bateria, Integer pendientesCola, Boolean activo,
        String tipo, String propiedad) {
}
