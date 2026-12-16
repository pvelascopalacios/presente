package mx.com.checador.publico;

/** Lo único que se muestra de una empresa antes de iniciar sesión. */
public record EmpresaPublicaDto(String clave, String nombre, boolean activo, boolean pausaPorPago) {
}
