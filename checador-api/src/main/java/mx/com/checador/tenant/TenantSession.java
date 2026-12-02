package mx.com.checador.tenant;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Fija la empresa a mitad de una transacción, cuando se conoce después de empezar
 * (login, refresh). En el resto de los casos lo hace TenantTransactionAspect.
 */
@Component
@RequiredArgsConstructor
public class TenantSession {

    private final JdbcTemplate jdbcTemplate;

    public void fijar(Long empresaId) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("TenantSession.fijar requiere una transacción activa");
        }
        TenantContext.set(empresaId);
        jdbcTemplate.queryForObject("SELECT set_config('app.empresa_id', ?, true)", String.class, empresaId.toString());
    }
}
