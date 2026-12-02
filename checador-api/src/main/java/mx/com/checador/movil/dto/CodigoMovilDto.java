package mx.com.checador.movil.dto;

import java.time.Instant;

/** El código se muestra una sola vez; el empleado lo escribe en la app de su celular. */
public record CodigoMovilDto(MovilDto movil, String codigoVinculacion, Instant expira) {
}
