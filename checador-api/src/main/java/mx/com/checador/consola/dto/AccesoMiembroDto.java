package mx.com.checador.consola.dto;

/** Se muestra una sola vez: la persona la cambia al entrar. */
public record AccesoMiembroDto(String correo, String contrasenaTemporal, String direccion, MiembroConsolaDto miembro) {
}
