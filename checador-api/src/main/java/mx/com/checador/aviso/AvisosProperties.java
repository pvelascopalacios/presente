package mx.com.checador.aviso;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Avisos por correo.
 *
 * @param activos   apaga todos los envíos programados (las pruebas desde el panel siguen funcionando)
 * @param remitente dirección que aparece como remitente; debe pertenecer al dominio verificado en el proveedor
 * @param panelUrl  dirección del panel para las ligas del correo; con {clave} usa el subdominio de la empresa
 */
@ConfigurationProperties(prefix = "checador.avisos")
public record AvisosProperties(Boolean activos, String remitente, String panelUrl) {

    public AvisosProperties {
        if (activos == null) {
            activos = true;
        }
        if (remitente == null || remitente.isBlank()) {
            remitente = "avisos@presentechecador.com";
        }
        if (panelUrl == null || panelUrl.isBlank()) {
            panelUrl = "http://localhost:4200";
        }
    }

    /** Dirección del panel de una empresa, sin diagonal final. */
    public String panel(String claveEmpresa) {
        String base = panelUrl.replaceAll("/+$", "");
        return base.contains("{clave}") ? base.replace("{clave}", claveEmpresa) : base;
    }
}
