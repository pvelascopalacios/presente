package mx.com.checador.contacto;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Borra las solicitudes de contacto con más de {@code conservacionMeses} meses, salvo las que ya son clientes
 * (así lo dice la política de privacidad).
 */
@Slf4j
@Component
@RequiredArgsConstructor
class ContactoLimpiezaJob {

    private final JdbcTemplate jdbc;
    private final ContactoProperties props;

    @Scheduled(cron = "0 20 4 * * *", zone = "America/Mexico_City")
    void limpiar() {
        int borradas = jdbc.update("""
                DELETE FROM solicitud_contacto
                WHERE estado <> 'CLIENTE' AND creada_en < now() - make_interval(months => ?)""",
                props.conservacionMeses());
        if (borradas > 0) {
            log.info("Se borraron {} solicitudes de contacto con más de {} meses", borradas, props.conservacionMeses());
        }
    }
}
