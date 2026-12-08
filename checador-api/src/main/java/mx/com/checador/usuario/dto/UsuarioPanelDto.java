package mx.com.checador.usuario.dto;

import mx.com.checador.domain.seguridad.Rol;

import java.time.Instant;
import java.util.List;

/**
 * Usuario del panel para la pantalla de administración.
 * areas: las áreas que dirige su empleado. personas: cuántas personas activas ve según su alcance.
 * plantilla, permisos, alcance y sucursales: lo que puede hacer y a quién ve (el administrador, todo).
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
        boolean esYo,
        String plantilla,
        List<String> permisos,
        String alcance,
        List<Long> sucursales,
        List<String> sucursalesNombres,
        boolean titular,
        boolean titularPendiente) {
}
