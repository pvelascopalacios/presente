package mx.com.checador.jornada;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mx.com.checador.tenant.TenantContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.List;

/**
 * Cierre del día: recorre las empresas activas y recalcula los últimos días ya terminados.
 * Corre cada hora (cada sucursal puede tener su propia zona horaria); es idempotente.
 */
@Slf4j
@Configuration
@EnableScheduling
@RequiredArgsConstructor
public class CierreDiaJob {

    private final JdbcTemplate jdbcTemplate;
    private final JornadaService jornadas;

    @Scheduled(cron = "${checador.jornada.cierre-cron:0 10 * * * *}")
    public void cerrar() {
        // empresas_activas() es SECURITY DEFINER: lista empresas sin tener una fijada.
        List<Long> empresas = jdbcTemplate.queryForList("SELECT empresas_activas()", Long.class);
        for (Long empresaId : empresas) {
            try {
                TenantContext.set(empresaId);
                int n = jornadas.cerrarDias();
                log.debug("Cierre de jornadas: empresa {}, {} días recalculados", empresaId, n);
            } catch (RuntimeException ex) {
                log.error("Falló el cierre de jornadas de la empresa {}", empresaId, ex);
            } finally {
                TenantContext.clear();
            }
        }
    }
}
