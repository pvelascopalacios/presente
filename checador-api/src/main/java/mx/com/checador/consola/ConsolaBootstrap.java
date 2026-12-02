package mx.com.checador.consola;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Al arrancar: si no hay ningún superadministrador y el .env trae CONSOLA_ADMIN_CORREO y
 * CONSOLA_ADMIN_PASSWORD, lo crea. Después de la primera vez esas variables ya no se usan
 * (conviene borrarlas del .env y cambiar la contraseña desde la consola).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ConsolaBootstrap implements ApplicationRunner {

    private final ConsolaAuthService auth;
    private final ConsolaProperties props;

    @Override
    public void run(ApplicationArguments args) {
        try {
            if (auth.hayAdmins()) {
                return;
            }
            if (vacio(props.adminCorreo()) || vacio(props.adminPassword())) {
                log.warn("No hay superadministradores de la consola. Define CONSOLA_ADMIN_CORREO y "
                        + "CONSOLA_ADMIN_PASSWORD en el .env y reinicia para crear el primero.");
                return;
            }
            if (props.adminPassword().length() < 12) {
                log.warn("CONSOLA_ADMIN_PASSWORD debe tener al menos 12 caracteres: no se creó el superadministrador.");
                return;
            }
            if (auth.crearPrimeroSiNoHay(props.adminCorreo(), props.adminNombre(), props.adminPassword())) {
                log.info("Se creó el primer superadministrador de la consola: {}", props.adminCorreo());
            }
        } catch (RuntimeException e) {
            log.error("No se pudo revisar o crear el superadministrador de la consola", e);
        }
    }

    private static boolean vacio(String s) {
        return s == null || s.isBlank();
    }
}
