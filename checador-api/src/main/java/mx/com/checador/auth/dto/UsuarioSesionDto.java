package mx.com.checador.auth.dto;

import mx.com.checador.domain.seguridad.Rol;

import java.util.List;

/**
 * debeCambiarPassword: el panel lleva a la pantalla de cambio y la API rechaza lo demás hasta que lo haga.
 * permisos y alcance: solo cuentan para el usuario con permisos (rol JEFE_AREA); el panel arma su menú con ellos.
 */
public record UsuarioSesionDto(Long usuarioId, Long empresaId, Long empleadoId, String correo, Rol rol,
                               boolean debeCambiarPassword, String plantilla, List<String> permisos, String alcance) {
}
