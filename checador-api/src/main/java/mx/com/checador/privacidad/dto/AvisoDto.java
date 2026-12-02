package mx.com.checador.privacidad.dto;

import java.time.Instant;

public record AvisoDto(Long avisoPrivacidadId, int version, String responsable, String domicilio, String correoArco,
                       String encargado, String texto, String textoHash, Instant publicadoEn, String publicadoPor) {
}
