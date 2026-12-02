package mx.com.checador.consola;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Consola de administración (dueños del sistema).
 *
 * @param sesionMinutos  vigencia del token de la consola; al vencer, se vuelve a entrar
 * @param dominioBase    dominio de los paneles de las empresas: clave.dominioBase (p. ej. midominio.com)
 * @param adminCorreo    primer superadministrador: se crea al arrancar si todavía no hay ninguno
 * @param adminNombre    nombre del primer superadministrador
 * @param adminPassword  contraseña del primer superadministrador (solo se usa para crearlo)
 */
@ConfigurationProperties(prefix = "checador.consola")
public record ConsolaProperties(int sesionMinutos, String dominioBase, String adminCorreo, String adminNombre,
                                String adminPassword) {

    public ConsolaProperties {
        if (sesionMinutos <= 0) {
            sesionMinutos = 120;
        }
        if (dominioBase == null || dominioBase.isBlank()) {
            dominioBase = "midominio.com";
        }
    }

    public String direccionPanel(String clave) {
        return "https://" + clave + "." + dominioBase;
    }
}
