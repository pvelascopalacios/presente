package mx.com.checador.usuario.dto;

import mx.com.checador.domain.seguridad.Rol;

import java.time.Instant;
import java.util.List;

/**
 * Usuario del panel para la pantalla de administración.
 * areas/personas: lo que alcanza un jefe de área (las áreas cuyo jefe es su empleado).
 */
public record UsuarioPanelDto(
        Long usuarioId,
        String correo,
        Rol rol,
        Long empleadoId,
        String empleado,
        String numeroEmpleado,
        List<String> areas,
        int personas,
        boolean activo,
        Instant bloqueadoHasta,
        boolean debeCambiarPassword,
        Instant ultimoAcceso,
        Instant creadoEn,
        Instant actualizadoEn,
        boolean esYo) {
}
