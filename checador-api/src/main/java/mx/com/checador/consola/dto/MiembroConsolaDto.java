package mx.com.checador.consola.dto;

import java.time.Instant;

/** Un usuario de la consola en la pantalla Equipo. */
public record MiembroConsolaDto(Long adminId, String nombre, String correo, String rol, boolean activo,
                                boolean bloqueado, boolean pendienteActivar, Instant ultimoAcceso, Instant creadoEn) {
}
