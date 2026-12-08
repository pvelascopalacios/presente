package mx.com.checador.security;

import mx.com.checador.domain.seguridad.Permiso;
import mx.com.checador.domain.seguridad.Rol;

import java.util.Set;

/** permisos: los del token (solo cuentan para usuarios que no son ADMIN_RH; el administrador puede todo). */
public record CurrentUser(Long usuarioId, Long empresaId, Rol rol, Set<String> permisos) {

    public CurrentUser(Long usuarioId, Long empresaId, Rol rol) {
        this(usuarioId, empresaId, rol, Set.of());
    }

    public boolean esAdmin() {
        return rol == Rol.ADMIN_RH;
    }

    /** El administrador puede todo; el contador se rige por su rol, no por permisos. */
    public boolean puede(Permiso p) {
        return esAdmin() || (rol == Rol.JEFE_AREA && permisos.contains(p.name()));
    }
}
