package mx.com.checador.consola.dto;

import java.time.Instant;
import java.util.List;

/**
 * Titular de la cuenta de una empresa, para la consola.
 * administradores: a quién se le puede reasignar. historial: los cambios de titular (bitácora de la empresa).
 */
public record TitularConsolaDto(Long usuarioId, String correo, Instant desde, String pendienteCorreo,
                                Instant pendienteDesde, List<Opcion> administradores, List<Evento> historial) {

    public record Opcion(Long usuarioId, String correo) {
    }

    public record Evento(Instant fecha, String accion, String detalle) {
    }
}
