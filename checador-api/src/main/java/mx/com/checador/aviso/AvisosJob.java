package mx.com.checador.aviso;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mx.com.checador.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * Cada 5 minutos revisa, empresa por empresa, qué avisos tocan y los manda. Lo que sale se marca en aviso_enviado,
 * así que una caída del servidor de correo solo retrasa el aviso: se reintenta en la siguiente vuelta.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AvisosJob {

    private final JdbcTemplate jdbc;
    private final AvisoService avisos;
    private final CorreoSender sender;
    private final AvisosProperties props;

    @Scheduled(cron = "${checador.avisos.cron:0 */5 * * * *}")
    public void enviar() {
        if (!props.activos()) {
            return;
        }
        Instant ahora = Instant.now();
        List<Long> empresas = jdbc.queryForList("SELECT empresas_activas()", Long.class);
        for (Long empresaId : empresas) {
            try {
                TenantContext.set(empresaId);
                int enviados = 0;
                for (Mensaje m : avisos.pendientes(ahora)) {
                    try {
                        if (!m.vacio()) {
                            sender.enviar(m);
                            enviados++;
                        }
                        avisos.marcar(m.usuarioId(), m.claves());
                    } catch (MailException ex) {
                        log.warn("No salió un aviso de la empresa {} (usuario {}): {}", empresaId, m.usuarioId(),
                                ex.getMessage());
                    }
                }
                if (enviados > 0) {
                    log.info("Avisos por correo: empresa {}, {} enviados", empresaId, enviados);
                }
            } catch (RuntimeException ex) {
                log.error("Fallaron los avisos por correo de la empresa {}", empresaId, ex);
            } finally {
                TenantContext.clear();
            }
        }
    }

    /** Una vez al día borra el registro de lo enviado hace más de 120 días. */
    @Scheduled(cron = "0 40 4 * * *", zone = "America/Mexico_City")
    public void limpiar() {
        List<Long> empresas = jdbc.queryForList("SELECT empresas_activas()", Long.class);
        for (Long empresaId : empresas) {
            try {
                TenantContext.set(empresaId);
                avisos.limpiar();
            } catch (RuntimeException ex) {
                log.error("Falló la limpieza de avisos de la empresa {}", empresaId, ex);
            } finally {
                TenantContext.clear();
            }
        }
    }
}
