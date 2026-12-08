package mx.com.checador.usuario.dto;

import java.time.Instant;

/**
 * Titular de la cuenta y, si la hay, la transferencia que espera respuesta.
 * soyTitular / soyPendiente: lo que puede hacer quien pregunta (transferir y cancelar, o aceptar y rechazar).
 */
public record TitularDto(Long titularId, String titularCorreo, Instant desde, Long pendienteId, String pendienteCorreo,
                         Instant pendienteDesde, boolean soyTitular, boolean soyPendiente) {
}
