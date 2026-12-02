package mx.com.checador.jornada;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mx.com.checador.tenant.TenantContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Pide recalcular la jornada cuando cambia una checada (nueva, corregida, anulada o rechazada).
 * Se ejecuta DESPUÉS de confirmar la transacción de la checada: la checada nunca depende del
 * cálculo. Si el cálculo falla, solo se registra en el log y la tarea de cierre lo repone.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JornadaRecalculo {

    private final JornadaService jornadas;

    public void alConfirmar(Long empleadoId, Instant momento) {
        despuesDeConfirmar(() -> jornadas.recalcularAlrededor(empleadoId, momento), empleadoId);
    }

    /** Para incidencias: recalcula todos los días del periodo que ya pasaron. */
    public void alConfirmarPeriodo(Long empleadoId, LocalDate desde, LocalDate hasta) {
        despuesDeConfirmar(() -> jornadas.recalcularPeriodo(empleadoId, desde, hasta), empleadoId);
    }

    private void despuesDeConfirmar(Runnable calculo, Long empleadoId) {
        Long empresaId = TenantContext.require();
        Runnable tarea = () -> {
            Long previa = TenantContext.get().orElse(null);
            try {
                TenantContext.set(empresaId);
                calculo.run();
            } catch (RuntimeException ex) {
                log.warn("No se pudo recalcular la jornada del empleado {}; recalcula el periodo desde el panel "
                        + "o espera la tarea de cierre", empleadoId, ex);
            } finally {
                if (previa == null) {
                    TenantContext.clear();
                } else {
                    TenantContext.set(previa);
                }
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    tarea.run();
                }
            });
        } else {
            tarea.run();
        }
    }
}
