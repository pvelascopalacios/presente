package mx.com.checador.tenant;

import lombok.RequiredArgsConstructor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Al entrar a cualquier método @Transactional de un @Service, fija la empresa en PostgreSQL:
 * {@code set_config('app.empresa_id', ?, true)}. El tercer parámetro (true) hace que el valor
 * dure solo esa transacción, así que una conexión reciclada del pool nunca hereda otra empresa.
 * Las políticas RLS usan ese valor; sin él, las consultas no devuelven filas.
 *
 * Regla: todo acceso a datos pasa por un método @Transactional de un @Service.
 */
@Aspect
@Component
@Order(1)
@RequiredArgsConstructor
public class TenantTransactionAspect {

    private final JdbcTemplate jdbcTemplate;

    @Around("execution(public * mx.com.checador..*(..)) && "
            + "@within(org.springframework.stereotype.Service) && "
            + "(@within(org.springframework.transaction.annotation.Transactional) || "
            + "@annotation(org.springframework.transaction.annotation.Transactional))")
    public Object fijarEmpresa(ProceedingJoinPoint pjp) throws Throwable {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TenantContext.get().ifPresent(empresaId ->
                    jdbcTemplate.queryForObject("SELECT set_config('app.empresa_id', ?, true)",
                            String.class, empresaId.toString()));
        }
        return pjp.proceed();
    }
}
