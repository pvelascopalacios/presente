package mx.com.checador.privacidad.dto;

import java.util.List;

/**
 * Lo que ve RH en Configuración: el aviso vigente, sus versiones anteriores, la liga pública y
 * cuántos empleados activos firmaron el acuerdo que lo incluye.
 */
public record PrivacidadDto(AvisoDto vigente, List<AvisoDto> anteriores, String ligaPublica, int firmaron, int empleados) {
}
