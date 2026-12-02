package mx.com.checador.consola.dto;

import java.time.Instant;

public record ActividadConsolaDto(Long actividadId, Instant fecha, String admin, String rol, String accion,
                                  Long empresaId, String empresa, String detalle) {
}
