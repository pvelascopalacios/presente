package mx.com.checador.contador;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Acceso de contadores externos.
 *
 * @param sesionMinutos vigencia de la sesión para elegir empresa (una jornada de trabajo); al vencer, se vuelve a entrar
 */
@ConfigurationProperties(prefix = "checador.contador")
public record ContadorProperties(int sesionMinutos) {

    public ContadorProperties {
        if (sesionMinutos <= 0) {
            sesionMinutos = 600;
        }
    }
}
