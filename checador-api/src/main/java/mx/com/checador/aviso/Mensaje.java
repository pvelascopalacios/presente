package mx.com.checador.aviso;

import java.util.List;

/**
 * Un correo listo para salir y las claves que se marcan como enviadas cuando sale.
 * Sin html (null) solo se marcan las claves: por ejemplo, un día sin nada que reportar.
 */
record Mensaje(Long usuarioId, String para, String remitenteNombre, String responderA, String asunto, String html,
               String texto, String ligaBaja, List<String> claves) {

    boolean vacio() {
        return html == null;
    }
}
