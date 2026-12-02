package mx.com.checador.consola.dto;

import java.util.List;

/**
 * Quien entró a la consola.
 * rol: DUENO, COBRANZA, SOPORTE o VENTAS. permisos: VER, ALTA, COBRANZA, SOPORTE, EQUIPO.
 */
public record AdminConsolaDto(Long adminId, String nombre, String correo, String rol, List<String> permisos,
                              boolean debeCambiarPassword) {
}
