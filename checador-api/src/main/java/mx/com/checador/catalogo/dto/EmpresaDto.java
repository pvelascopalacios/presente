package mx.com.checador.catalogo.dto;

import java.time.Instant;

/** Datos generales de la empresa (salen en reportes y en el acuerdo de registro). */
public record EmpresaDto(
        Long empresaId,
        String clave,
        String razonSocial,
        String nombreComercial,
        String rfc,
        String zonaHoraria,
        String avisoPrivacidadUrl,
        Instant actualizadoEn) {
}
