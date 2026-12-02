package mx.com.checador.consola;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mx.com.checador.tenant.TenantContext;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Una vez al día suspende las empresas con el pago vencido más los días de gracia
 * (las que tienen la suspensión automática encendida y no están en prueba).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SuspensionJob {

    private final ConsolaService consola;

    @Scheduled(cron = "${checador.consola.suspension-cron:0 30 6 * * *}", zone = "America/Mexico_City")
    public void suspenderVencidas() {
        try {
            List<Long> ids = consola.suspenderVencidas();
            if (!ids.isEmpty()) {
                log.warn("Suspensión automática por falta de pago: empresas {}", ids);
            }
        } catch (RuntimeException e) {
            log.error("Falló la suspensión automática de empresas vencidas", e);
        } finally {
            TenantContext.clear();
        }
    }
}
