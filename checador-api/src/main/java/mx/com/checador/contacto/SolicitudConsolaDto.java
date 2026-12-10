package mx.com.checador.contacto;

import java.time.OffsetDateTime;

/** Una solicitud del formulario, como la ve la consola. */
public record SolicitudConsolaDto(Long solicitudId, String motivo, String nombre, String empresa, String telefono,
                                  String correo, String empleados, String mensaje, String estado, String nota,
                                  boolean correoEnviado, OffsetDateTime creadaEn, OffsetDateTime actualizadaEn,
                                  String actualizadaPor) {
}
