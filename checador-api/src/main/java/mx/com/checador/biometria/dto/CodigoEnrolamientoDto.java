package mx.com.checador.biometria.dto;

import java.time.Instant;

/** Se muestra una sola vez en el panel; el empleado lo teclea en la tablet. */
public record CodigoEnrolamientoDto(Long empleadoId, String empleado, String codigo, Instant expira) {
}
