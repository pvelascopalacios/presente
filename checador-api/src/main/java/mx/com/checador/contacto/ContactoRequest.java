package mx.com.checador.contacto;

/**
 * Lo que manda el formulario. {@code sitio} es un campo invisible: las personas no lo ven y lo dejan vacío;
 * los robots que llenan todo lo llenan, y esas solicitudes se descartan sin avisar.
 */
public record ContactoRequest(String motivo, String nombre, String empresa, String telefono, String correo,
                              String empleados, String mensaje, Boolean aceptaPrivacidad, String sitio) {
}
