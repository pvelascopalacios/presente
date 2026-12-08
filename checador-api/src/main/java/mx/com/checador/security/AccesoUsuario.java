package mx.com.checador.security;

import mx.com.checador.domain.seguridad.Permiso;

import java.util.List;
import java.util.Set;

/**
 * Permisos y alcance de un usuario del panel, tal como están guardados.
 * alcance: TODO, SUCURSALES (las de la lista) o AREAS (las que dirige su empleado).
 */
public record AccesoUsuario(String plantilla, Set<Permiso> permisos, String alcance, List<Long> sucursales, Long empleadoId) {

    public static final String TODO = "TODO";
    public static final String SUCURSALES = "SUCURSALES";
    public static final String AREAS = "AREAS";

    public List<String> nombresPermisos() {
        return permisos.stream().map(Enum::name).sorted().toList();
    }
}
