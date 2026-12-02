package mx.com.checador.security;

import mx.com.checador.domain.seguridad.Rol;

public record CurrentUser(Long usuarioId, Long empresaId, Rol rol) {
}
