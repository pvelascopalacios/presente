package mx.com.checador.kiosco.dto;

/**
 * El token se entrega una sola vez; el aparato lo guarda en almacenamiento seguro.
 * modo: TABLET (fija en la sucursal), CUADRILLA (celular de un equipo de trabajo: checan los de la sucursal,
 * con ubicación) o PERSONAL (celular de un solo empleado, con ubicación).
 */
public record VinculacionDto(String token, Long dispositivoId, String codigo, Long sucursalId, String sucursal,
                             String modo, Long empleadoId, String numeroEmpleado, String empleado) {
}
