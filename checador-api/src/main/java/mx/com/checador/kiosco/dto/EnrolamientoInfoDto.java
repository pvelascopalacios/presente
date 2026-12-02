package mx.com.checador.kiosco.dto;

import java.time.Instant;

public record EnrolamientoInfoDto(Long empleadoId, String numeroEmpleado, String nombre, Instant codigoExpira,
                                  Instant consentimientoOtorgado, int minPlantillas, int maxPlantillas) {
}
