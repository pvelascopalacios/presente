package mx.com.checador.contacto;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Formulario de contacto de la página principal.
 *
 * @param destino           a dónde llega cada solicitud (alias de soporte)
 * @param maxPorIpHora      solicitudes por hora desde una misma conexión
 * @param maxGlobalHora     tope de solicitudes por hora en total (frena un ataque desde muchas conexiones)
 * @param conservacionMeses meses que se guardan las que no se volvieron clientes
 */
@ConfigurationProperties(prefix = "checador.contacto")
public record ContactoProperties(String destino, Integer maxPorIpHora, Integer maxGlobalHora,
                                 Integer conservacionMeses) {

    public ContactoProperties {
        if (destino == null || destino.isBlank()) {
            destino = "soporte@presentechecador.mx";
        }
        if (maxPorIpHora == null || maxPorIpHora < 1) {
            maxPorIpHora = 5;
        }
        if (maxGlobalHora == null || maxGlobalHora < 1) {
            maxGlobalHora = 60;
        }
        if (conservacionMeses == null || conservacionMeses < 1) {
            conservacionMeses = 12;
        }
    }
}
