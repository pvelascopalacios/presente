package mx.com.checador.consola;

import java.util.List;

/** Resultado con mensajes para mostrar (avisos además del "listo"). */
public record ConResultado<T>(T data, List<String> mensajes) {
}
