package mx.com.checador.common;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.Map;

/**
 * Formato único de respuesta.
 * ok = resultado, messages = textos para mostrar al usuario, data = contenido,
 * errors = errores por campo (solo en validaciones).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(boolean ok, List<String> messages, T data, Map<String, String> errors) {
}
