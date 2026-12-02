package mx.com.checador.usuario.dto;

/** Se muestra una sola vez: no se guarda en claro en ningún lado. */
public record ContrasenaTemporalDto(UsuarioPanelDto usuario, String contrasenaTemporal) {
}
