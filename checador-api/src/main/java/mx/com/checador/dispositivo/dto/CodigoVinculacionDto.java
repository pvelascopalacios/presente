package mx.com.checador.dispositivo.dto;

import java.time.Instant;

/** El código se muestra una sola vez; se teclea en la tablet. */
public record CodigoVinculacionDto(DispositivoDto dispositivo, String codigoVinculacion, Instant expira) {
}
