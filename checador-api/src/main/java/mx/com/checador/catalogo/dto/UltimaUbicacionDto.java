package mx.com.checador.catalogo.dto;

import java.time.Instant;

/** La checada desde celular más reciente de una sucursal: sirve para tomar el punto de la zona. */
public record UltimaUbicacionDto(double latitud, double longitud, Double precisionM, String direccion,
                                 String empleado, Instant tsChecada) {
}
