package mx.com.checador.movil.dto;

import java.time.Instant;

/**
 * Checada móvil de un empleado, para su ficha.
 * permitido: RH lo dejó checar desde su celular. vinculado: ya hay un celular con la app ligado a él.
 */
public record MovilDto(
        boolean permitido, boolean vinculado, String equipo, Instant vinculadoEn, Instant ultimaConexion,
        String versionApp, Integer pendientesCola, Instant codigoExpira, Instant ultimaChecada) {
}
