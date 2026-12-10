package mx.com.checador.contacto;

/** Lo que la consola puede cambiar de una solicitud: el estado, la nota interna, o ambos (null = no cambia). */
public record SolicitudCambio(String estado, String nota) {
}
