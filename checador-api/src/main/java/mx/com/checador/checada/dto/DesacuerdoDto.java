package mx.com.checador.checada.dto;

import java.time.Instant;

/** Corrección con la que el trabajador dijo no estar de acuerdo y que RH aún no aclara. */
public record DesacuerdoDto(Long correccionId, Long empleadoId, String empleado, String numeroEmpleado,
                            String descripcion, String motivo, String corrigio, Instant respondidoEn, String folio) {
}
