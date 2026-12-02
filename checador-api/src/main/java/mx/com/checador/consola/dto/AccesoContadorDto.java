package mx.com.checador.consola.dto;

/** Se muestra una sola vez: correo, contraseña temporal y la dirección donde entra el contador. */
public record AccesoContadorDto(String correo, String contrasenaTemporal, String direccion, ContadorConsolaDto contador) {
}
