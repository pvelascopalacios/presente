package mx.com.checador.auth.dto;

import mx.com.checador.domain.seguridad.Rol;

/** debeCambiarPassword: el panel lleva a la pantalla de cambio y la API rechaza lo demás hasta que lo haga. */
public record UsuarioSesionDto(Long usuarioId, Long empresaId, Long empleadoId, String correo, Rol rol,
                               boolean debeCambiarPassword) {
}
