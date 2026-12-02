package mx.com.checador.consola.dto;

/** La contraseña temporal se muestra una sola vez. */
public record EmpresaCreadaDto(EmpresaConsolaDto empresa, String correoRh, String contrasenaTemporal) {
}
